package dev.freshproof.config;

import dev.freshproof.consumer.PersonConsumer;
import dev.freshproof.outbox.OutboxRelay;
import dev.freshproof.canon.CanonStore;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.sql.Timestamp;

@Component
public class Observability {
    public Observability(MeterRegistry metrics,PersonConsumer consumer,OutboxRelay relay,CanonStore canon,Clock clock) {
        metrics.gauge("consumer_position",consumer,c -> c.position);
        metrics.gauge("consumer_lag",consumer,c -> Math.max(0,relay.endOffset-c.consumedOffset));
        metrics.gauge("canon_fallback_rps",metrics,m -> {
            var counter=m.find("canon_fallback_requests").counter();
            // The gauge exposes process-lifetime average; Prometheus rate is the moving-window view.
            return counter==null?0:counter.count()/Math.max(1,java.lang.management.ManagementFactory.getRuntimeMXBean().getUptime()/1000.0);
        });
        metrics.gauge("source_watermark_age_seconds",canon,c -> {
            var values=c.jdbc.queryForList("SELECT complete_up_to FROM canon.source_watermark WHERE source='employment'",Timestamp.class);
            return values.isEmpty()?-1:Math.max(0,java.time.Duration.between(values.getFirst().toInstant(),clock.instant()).toSeconds());
        });
        metrics.gauge("external_completeness_not_claimed",canon,c -> c.jdbc.queryForObject("SELECT count(*) FROM canon.decision WHERE external_completeness='NOT_CLAIMED'",Long.class));
        for(String name:java.util.List.of("cache_publish_rejected","cache_floor_missing","cache_guarded_miss","cache_hits","cache_misses","obligation_violated","obligation_unconfirmed","canon_fallback_requests","canon_fallback_rejected","reconcile_checked","reconcile_mismatch","reconcile_deferred")) metrics.counter(name);
        for(String reason:java.util.List.of("verification_unavailable","condition_not_met")) metrics.counter("token_read_pending","reason",reason);
    }
}
