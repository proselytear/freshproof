package dev.freshproof.obligation;

import dev.freshproof.canon.CanonStore;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.sql.Timestamp;
import java.util.Map;

@Component
public class Obligations {
    private final CanonStore canon;
    private final Clock clock;
    private final MeterRegistry metrics;
    public Obligations(CanonStore canon, Clock clock, MeterRegistry metrics) {
        this.canon=canon; this.clock=clock; this.metrics=metrics;
        metrics.gauge("obligations_open",this,o -> o.number("SELECT count(*) FROM canon.delivery_obligation WHERE status='OPEN'"));
        metrics.gauge("completed_frontier",this,o -> o.frontier());
        metrics.gauge("obligation_oldest_open_seconds",this,o -> o.oldestAge());
    }
    private long number(String sql) { return canon.jdbc.queryForObject(sql,Long.class); }
    public long frontier() {
        return canon.jdbc.queryForObject("""
            WITH eligible AS (SELECT * FROM canon.delivery_obligation
              WHERE scope='persons')
            SELECT COALESCE((SELECT min(seq)-1 FROM eligible WHERE status <> 'CONFIRMED'),
                            (SELECT max(seq) FROM eligible),0)
            """,Long.class);
    }
    public double oldestAge() {
        var timestamps=canon.jdbc.queryForList("SELECT min(created_at) FROM canon.delivery_obligation WHERE status='OPEN'",Timestamp.class);
        return timestamps.getFirst()==null ? 0 : Math.max(0,java.time.Duration.between(timestamps.getFirst().toInstant(),clock.instant()).toSeconds());
    }
    @Scheduled(fixedDelay=200)
    public void observe() {
        Timestamp now = Timestamp.from(clock.instant());
        var newlyViolated = canon.jdbc.queryForList("""
            UPDATE canon.delivery_obligation SET status='VIOLATED', violated_at=?
            WHERE status='OPEN' AND violated_at IS NULL AND deadline_at < ? RETURNING seq
            """, Long.class, now, now);
        countAfterCommit(newlyViolated.size());
    }
    public void confirm(long person,long revision) {
        Timestamp now = Timestamp.from(clock.instant());
        var violations = canon.jdbc.queryForList("""
            WITH previous AS MATERIALIZED (
              SELECT seq, violated_at IS NULL AND deadline_at < ? AS first_violation
              FROM canon.delivery_obligation
              WHERE scope='persons' AND entity_id=? AND revision<=? AND status<>'CONFIRMED'
              FOR UPDATE
            )
            UPDATE canon.delivery_obligation o SET status='CONFIRMED', confirmed_at=?,
              violated_at=CASE WHEN p.first_violation THEN ? ELSE o.violated_at END
            FROM previous p WHERE o.seq=p.seq RETURNING p.first_violation
            """, Boolean.class, now, Long.toString(person), revision, now, now);
        countAfterCommit(violations.stream().filter(Boolean.TRUE::equals).count());
    }
    private void countAfterCommit(long count) {
        if (count == 0) return;
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override public void afterCommit() { metrics.counter("obligation_violated").increment(count); }
                });
        } else metrics.counter("obligation_violated").increment(count);
    }
    public void unconfirmed(long seq) {
        canon.jdbc.update("UPDATE canon.delivery_obligation SET status='UNCONFIRMED',detail='DLT' WHERE seq=?",seq);
        metrics.counter("obligation_unconfirmed").increment();
    }
    public Map<String,Object> row(long seq) { return canon.jdbc.queryForMap("SELECT * FROM canon.delivery_obligation WHERE seq=?",seq); }
    public String status(long seq) { return row(seq).get("status").toString(); }
}
