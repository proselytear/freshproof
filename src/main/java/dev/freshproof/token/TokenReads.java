package dev.freshproof.token;

import dev.freshproof.canon.*;
import dev.freshproof.cache.CardCache;
import dev.freshproof.projection.ProjectionStore;
import dev.freshproof.demo.*;
import dev.freshproof.budget.CanonBudget;
import dev.freshproof.budget.CanonWork;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.core.env.Environment;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.*;

@Service
public class TokenReads {
    private static final org.slf4j.Logger log=org.slf4j.LoggerFactory.getLogger(TokenReads.class);
    public record Reply(String status,String reason,Card card,String path,long remainingMs) {}
    private final TokenService tokens;
    private final CardCache cache;
    private final ProjectionStore projection;
    private final JdbcTemplate fallback;
    private final Modes modes;
    private final Faults faults;
    private final DemoGate gate;
    private final CanonBudget budget;
    private final MeterRegistry metrics;
    private final long timeout, reserve;
    private final CanonWork work;
    private final ExecutorService executor=Executors.newVirtualThreadPerTaskExecutor();
    public TokenReads(TokenService tokens,CardCache cache,ProjectionStore projection,@Qualifier("fallbackJdbc") JdbcTemplate fallback,
                      Modes modes,Faults faults,DemoGate gate,CanonBudget budget,MeterRegistry metrics,Environment env,CanonWork work) {
        this.tokens=tokens;this.cache=cache;this.projection=projection;this.fallback=fallback;this.modes=modes;this.faults=faults;this.gate=gate;this.budget=budget;this.metrics=metrics;
        timeout=env.getProperty("freshproof.read.deadline-ms",Long.class,300L); reserve=env.getProperty("freshproof.read.canon-reserve-ms",Long.class,100L);
        this.work=work;
    }
    private boolean eligible(Card c,TokenService.Claims need) { return c!=null && c.epoch().equals(need.epoch()) && c.revision()>=need.minPersonRevision(); }
    private Reply ok(Card c,String path,Deadline d) { metrics.counter("token_read_completed","path",path).increment();log.info("read person={} revision={} path={} [замер этого запуска]",c.person(),c.revision(),path); return new Reply("OK",null,c,path,d.remainingMs()); }
    private Reply pending(String reason,Deadline d,long person) { log.info("read person={} revision=unknown path=pending reason={} [замер этого запуска]",person,reason); metrics.counter("token_read_pending","reason",reason).increment(); return new Reply("PENDING",reason,null,"pending",d.remainingMs()); }
    public Reply read(long id,String token) {
        Deadline deadline=new Deadline(timeout);
        var need=tokens.validate(token,id);
        try {
            if((modes.readPolicy == Modes.ReadPolicy.CANON_FIRST) || (modes.readPolicy == Modes.ReadPolicy.CANON_ALWAYS)) return canon(id,need,deadline);
            Card c=deadline.call(executor,() -> { delay(faults.cacheDelayMs); return cache.get(id); });
            if(eligible(c,need)) return ok(c,"cache",deadline);
            if(modes.readPolicy == Modes.ReadPolicy.CACHE_ONLY) return pending("condition_not_met",deadline,id);
            c=deadline.call(executor,() -> projection.read(id));
            if(eligible(c,need)) { publish(c,deadline); return ok(c,"projection",deadline); }
            deadline.call(executor,() -> { gate.reach("token.before-wait");return null; });
            while(deadline.remainingMs()>reserve) {
                c=deadline.call(executor,() -> projection.read(id));
                if(eligible(c,need)) { publish(c,deadline); return ok(c,"wait",deadline); }
                projection.awaitChange(Math.min(10,Math.max(1,deadline.remainingMs()-reserve)));
            }
            return canon(id,need,deadline);
        } catch(Exception e) { return pending("verification_unavailable",deadline,id); }
    }
    private void publish(Card c,Deadline d) throws Exception { d.call(executor,() -> { gate.reach("token.before-publish"); cache.publishProjection(c,d.remainingMs()); return null; }); }
    private Reply canon(long id,TokenService.Claims need,Deadline deadline) {
        if(deadline.remainingMs()==0) return pending("verification_unavailable",deadline,id);
        AutoCloseable permit=budget.tryAcquire();
        if(permit==null) return pending("verification_unavailable",deadline,id);
        java.util.concurrent.atomic.AtomicBoolean started=new java.util.concurrent.atomic.AtomicBoolean();
        var cancelled=new java.util.concurrent.atomic.AtomicBoolean();
        long began=System.nanoTime();
        try {
            Card c=deadline.call(executor,() -> {
                synchronized(started) {
                    if(cancelled.get()) throw new CancellationException();
                    started.set(true);
                }
                try(permit;var slot=work.enter(false,deadline.remainingMs())) {
                if(faults.canonUnavailable) throw new IllegalStateException("canon unavailable");
                delay(faults.canonDelayMs); gate.reach("canon.before-read");
                TransactionTemplate tx=new TransactionTemplate(new DataSourceTransactionManager(fallback.getDataSource()));
                return tx.execute(t -> {
                    long left=deadline.remainingMs(); if(left<=0) throw new IllegalStateException("deadline");
                    fallback.execute("SET LOCAL statement_timeout = "+left);
                    return CanonStore.readFrom(fallback,id);
                });
                }
            });
            return eligible(c,need)?ok(c,"canon",deadline):pending("condition_not_met",deadline,id);
        } catch(Exception e) {
            synchronized(started) {
                if(!started.get()) { cancelled.set(true);try { permit.close(); } catch(Exception ignored) { } }
            }
            return pending("verification_unavailable",deadline,id);
        } finally { metrics.timer("canon_fallback_duration").record(System.nanoTime()-began,TimeUnit.NANOSECONDS); }
    }
    /** Simulated service latency. Ordering in race scenarios uses DemoGate exclusively. */
    public static void delay(long millis) throws Exception {
        if(millis>0) new CompletableFuture<Void>().completeAsync(() -> null,CompletableFuture.delayedExecutor(millis,TimeUnit.MILLISECONDS)).get();
    }
    @PreDestroy void close() { executor.shutdownNow(); }
}
