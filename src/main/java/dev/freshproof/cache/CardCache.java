package dev.freshproof.cache;

import dev.freshproof.canon.Card;
import dev.freshproof.config.Json;
import dev.freshproof.demo.Modes;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import java.time.Duration;

/** All cache writes, including the unsafe teaching modes, go through this class. */
@Component
public class CardCache {
    private final StringRedisTemplate redis;
    private final Json json;
    private final dev.freshproof.projection.ProjectionStore projection;
    private final Modes modes;
    private final MeterRegistry metrics;
    private final long valueTtl, floorTtl;
    private final DefaultRedisScript<Long> raise = script("raiseFloor", Long.class);
    private final DefaultRedisScript<Long> publish = script("publishIfEligible", Long.class);
    private final DefaultRedisScript<List> get = script("guardedGet", List.class);
    private final ScheduledExecutorService invalidator=Executors.newSingleThreadScheduledExecutor();
    private final java.util.concurrent.atomic.AtomicLong belowFloor=new java.util.concurrent.atomic.AtomicLong();
    private volatile CompletableFuture<Void> secondDeletion=CompletableFuture.completedFuture(null);
    public CardCache(StringRedisTemplate redis, Json json, Modes modes, MeterRegistry metrics, Environment env, dev.freshproof.projection.ProjectionStore projection) {
        this.projection=projection; this.redis=redis; this.json=json; this.modes=modes; this.metrics=metrics;
        valueTtl=env.getProperty("freshproof.cache.value-ttl",Long.class,60L);
        floorTtl=env.getProperty("freshproof.cache.floor-ttl",Long.class,86400L);
        if(floorTtl<=valueTtl) throw new IllegalArgumentException("floor TTL must exceed value TTL");
        metrics.gauge("cache_hits_below_floor",belowFloor);
    }
    private static <T> DefaultRedisScript<T> script(String name, Class<T> type) {
        DefaultRedisScript<T> s=new DefaultRedisScript<>(); s.setLocation(new ClassPathResource("lua/"+name+".lua")); s.setResultType(type); return s;
    }
    public String valueKey(long id) { return "{person:"+id+"}:value"; }
    public String floorKey(long id) { return "{person:"+id+"}:floor"; }
    public Card get(long id) {
        if(modes.cache == Modes.CacheMode.FLOOR) {
            List<?> result=redis.execute(get,List.of(valueKey(id),floorKey(id)));
            long code=((Number)result.getFirst()).longValue();
            if(code != 1) {
                metrics.counter(code == -1 ? "cache_floor_missing" : "cache_guarded_miss").increment();
                metrics.counter("cache_misses").increment(); return null;
            }
            Card card=json.read(result.get(2).toString(),Card.class);
            if(card.revision()<((Number)result.get(3)).longValue()) { belowFloor.incrementAndGet();throw new IllegalStateException("cache below floor"); }
            metrics.counter("cache_hits").increment(); return card;
        }
        Object payload = redis.opsForHash().get(valueKey(id), "payload");
        metrics.counter(payload == null ? "cache_misses" : "cache_hits").increment();
        return payload == null ? null : json.read(payload.toString(), Card.class);
    }
    public enum Publication { PUBLISHED, REJECTED, FLOOR_MISSING }
    public boolean publish(Card card) { return publishResult(card) == Publication.PUBLISHED; }
    public Publication publishResult(Card card) {
        if(modes.cache == Modes.CacheMode.FLOOR) {
            Long result=redis.execute(publish,List.of(valueKey(card.person()),floorKey(card.person())),Long.toString(card.revision()),json.write(card),Long.toString(valueTtl));
            if (result == null) throw new IllegalStateException("Redis publication returned no result");
            if (result == -1) return Publication.FLOOR_MISSING;
            if (result != 1) { metrics.counter("cache_publish_rejected").increment(); return Publication.REJECTED; }
            return Publication.PUBLISHED;
        }
        redis.opsForHash().put(valueKey(card.person()), "rev", Long.toString(card.revision()));
        redis.opsForHash().put(valueKey(card.person()), "payload", json.write(card));
        redis.expire(valueKey(card.person()), Duration.ofSeconds(valueTtl));
        return Publication.PUBLISHED;
    }
    public Publication publishProjection(Card candidate, long timeoutMs) {
        Publication result = publishResult(candidate);
        if (result != Publication.FLOOR_MISSING) return result;
        Card current = projection.withLockedCard(candidate.person(), timeoutMs, card -> {
            raiseFloor(card.person(), card.revision());
            publishResult(card);
        });
        // The caller must reread the recovered value. Its original snapshot may be old.
        return current == null ? Publication.FLOOR_MISSING : Publication.REJECTED;
    }
    public void raiseFloor(long id, long revision) { redis.execute(raise,List.of(floorKey(id)),Long.toString(revision),Long.toString(floorTtl)); }
    public Long floor(long id) { String v=redis.opsForValue().get(floorKey(id)); return v == null ? null : Long.valueOf(v); }
    public void loseFloor(long id) { redis.delete(floorKey(id)); }
    public long hitsBelowFloor() { return belowFloor.get(); }
    public void afterApply(Card card) {
        // Even teaching modes maintain the watermark for delivery obligations.
        raiseFloor(card.person(),card.revision()); invalidate(card.person());
        if(modes.cache == Modes.CacheMode.DELAYED_INVALIDATION) {
            var completion=new CompletableFuture<Void>(); secondDeletion=completion;
            invalidator.schedule(() -> { try { invalidate(card.person()); completion.complete(null); } catch(Throwable e) { completion.completeExceptionally(e); } },20,TimeUnit.MILLISECONDS);
        }
    }
    public void awaitSecondDeletion() { secondDeletion.join(); }
    public void invalidate(long id) { redis.delete(valueKey(id)); }
    public void reset() {
        awaitSecondDeletion();
        // A new process must also remove keys left by the preceding demo run.
        Set<String> keys=new HashSet<>();
        try(var cursor=redis.scan(org.springframework.data.redis.core.ScanOptions.scanOptions().match("{person:*}:*").count(500).build())) {
            cursor.forEachRemaining(keys::add);
        }
        if(!keys.isEmpty()) redis.delete(keys);
    }
    @PreDestroy void close() { invalidator.shutdownNow(); }
}
