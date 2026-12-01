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
              WHERE scope='persons' AND txid < pg_snapshot_xmin(pg_current_snapshot()))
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
        int n=canon.jdbc.update("UPDATE canon.delivery_obligation SET status='VIOLATED', violated_at=? WHERE status='OPEN' AND deadline_at < ?",Timestamp.from(clock.instant()),Timestamp.from(clock.instant()));
        if(n>0) metrics.counter("obligation_violated").increment(n);
    }
    public void confirm(long person,long revision) {
        canon.jdbc.update("""
            UPDATE canon.delivery_obligation SET status='CONFIRMED',confirmed_at=?
            WHERE entity_id=? AND revision<=? AND status<>'CONFIRMED'
            """,Timestamp.from(clock.instant()),Long.toString(person),revision);
    }
    public void unconfirmed(long seq) {
        canon.jdbc.update("UPDATE canon.delivery_obligation SET status='UNCONFIRMED',detail='DLT' WHERE seq=?",seq);
        metrics.counter("obligation_unconfirmed").increment();
    }
    public Map<String,Object> row(long seq) { return canon.jdbc.queryForMap("SELECT * FROM canon.delivery_obligation WHERE seq=?",seq); }
    public String status(long seq) { return row(seq).get("status").toString(); }
}
