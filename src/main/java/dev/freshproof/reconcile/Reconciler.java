package dev.freshproof.reconcile;

import dev.freshproof.canon.*;
import dev.freshproof.projection.ProjectionStore;
import dev.freshproof.consumer.CardMapper;
import dev.freshproof.config.Json;
import dev.freshproof.demo.Modes;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.sql.Timestamp;
import java.util.*;
import io.micrometer.core.instrument.MeterRegistry;

@Component
public class Reconciler {
    public record Summary(long compared,long deferred,long mismatches,long reads,long nanos) {}
    private record Reference(long person,long revision,String status) {}
    private final CanonStore canon;
    private final ProjectionStore projection;
    private final CardMapper mapper;
    private final Modes modes;
    private final Json json;
    private final Clock clock;
    private final MeterRegistry metrics;
    public Reconciler(CanonStore canon,ProjectionStore projection,CardMapper mapper,Modes modes,Json json,Clock clock,MeterRegistry metrics) {
        this.canon=canon;this.projection=projection;this.mapper=mapper;this.modes=modes;this.json=json;this.clock=clock;
        this.metrics=metrics;
    }
    public Summary scan() {
        long start=System.nanoTime();
        List<Reference> references;
        if(modes.reference == Modes.ReferenceMode.SAME_MAPPER) references=canon.jdbc.query(CanonStore.CARD_SQL.replace(" WHERE p.person_id=?",""),(r,n) -> {
            var c=mapper.map(new Card(r.getLong(1),r.getLong(2),r.getString(3),r.getString(4),r.getString(5),r.getString(6),r.getString(7),r.getTimestamp(8).toInstant()));
            return new Reference(c.person(),c.revision(),c.status());
        });
        else references=canon.jdbc.query("SELECT p.person_id,p.revision,e.status FROM canon.person p JOIN canon.employment e USING(person_id)",
            (r,n) -> new Reference(r.getLong(1),r.getLong(2),r.getString(3)));
        Map<Long,Card> actual=new HashMap<>();
        projection.jdbc.query("SELECT payload FROM projection.person_card",r -> { var c=json.read(r.getString(1),Card.class);actual.put(c.person(),c); });
        long compared=0,deferred=0,mismatches=0;
        for(var expected:references) {
            Card c=actual.get(expected.person());
            if(c==null || c.revision()!=expected.revision()) { deferred++;continue; }
            compared++;
            if(!c.status().equals(expected.status())) {
                mismatches++;
                canon.jdbc.update("INSERT INTO canon.discrepancy VALUES (?,?,?,?,?) ON CONFLICT(person_id) DO UPDATE SET revision=EXCLUDED.revision,expected=EXCLUDED.expected,actual=EXCLUDED.actual,detected_at=EXCLUDED.detected_at",
                    c.person(),c.revision(),expected.status(),c.status(),Timestamp.from(clock.instant()));
            }
        }
        long elapsed=System.nanoTime()-start;
        metrics.counter("reconcile_checked").increment(compared);metrics.counter("reconcile_mismatch").increment(mismatches);metrics.counter("reconcile_deferred").increment(deferred);
        metrics.timer("reconcile_duration").record(elapsed,java.util.concurrent.TimeUnit.NANOSECONDS);
        return new Summary(compared,deferred,mismatches,references.size()+actual.size(),elapsed);
    }
}
