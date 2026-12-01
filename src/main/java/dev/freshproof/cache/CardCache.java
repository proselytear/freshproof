package dev.freshproof.cache;

import dev.freshproof.canon.Card;
import dev.freshproof.config.Json;
import dev.freshproof.demo.Modes;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import java.time.Duration;

/** All cache writes, including the unsafe teaching modes, go through this class. */
@Component
public class CardCache {
    private final StringRedisTemplate redis;
    private final Json json;
    private final Modes modes;
    private final MeterRegistry metrics;
    public CardCache(StringRedisTemplate redis, Json json, Modes modes, MeterRegistry metrics) { this.redis=redis; this.json=json; this.modes=modes; this.metrics=metrics; metrics.gauge("cache_hits_below_floor", 0); }
    public String valueKey(long id) { return "{person:"+id+"}:value"; }
    public String floorKey(long id) { return "{person:"+id+"}:floor"; }
    public Card get(long id) {
        Object payload = redis.opsForHash().get(valueKey(id), "payload");
        metrics.counter(payload == null ? "cache_misses" : "cache_hits").increment();
        return payload == null ? null : json.read(payload.toString(), Card.class);
    }
    public boolean publish(Card card) {
        redis.opsForHash().put(valueKey(card.person()), "rev", Long.toString(card.revision()));
        redis.opsForHash().put(valueKey(card.person()), "payload", json.write(card));
        redis.expire(valueKey(card.person()), Duration.ofSeconds(60));
        return true;
    }
    public void afterApply(Card card) { invalidate(card.person()); }
    public void invalidate(long id) { redis.delete(valueKey(id)); }
    public void reset() { for (long id : new long[]{42,77,43,44}) { invalidate(id); redis.delete(floorKey(id)); } }
}
