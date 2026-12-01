package dev.freshproof.outbox;

import dev.freshproof.canon.CanonStore;
import dev.freshproof.demo.DemoGate;
import dev.freshproof.demo.Modes;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.util.concurrent.TimeUnit;

@Component
public class OutboxRelay {
    private final CanonStore canon;
    private final KafkaTemplate<String,String> kafka;
    private final DemoGate gate;
    private final Modes modes;
    public volatile long endOffset;
    public final java.util.Set<Long> externalActions=java.util.concurrent.ConcurrentHashMap.newKeySet();
    public OutboxRelay(CanonStore canon, KafkaTemplate<String,String> kafka, DemoGate gate, Modes modes) { this.canon=canon; this.kafka=kafka; this.gate=gate; this.modes=modes; }
    @Scheduled(fixedDelay=200)
    public void tick() { if (modes.automatic) flush(); }
    public synchronized void flush() {
        canon.jdbc.query("SELECT seq,person_id,payload FROM canon.outbox WHERE NOT published AND event_type='PERSON' ORDER BY seq", rs -> {
            long seq=rs.getLong(1);
            gate.reach("relay.before-publish");
            try { endOffset=kafka.send("freshproof.persons", Long.toString(rs.getLong(2)),rs.getString(3)).get(10, TimeUnit.SECONDS).getRecordMetadata().offset()+1; }
            catch (Exception e) { throw new IllegalStateException("Kafka publish failed",e); }
            canon.jdbc.update("UPDATE canon.outbox SET published=true WHERE seq=?",seq);
        });
        // Synthetic external action, executed only after the decision transaction is visible.
        canon.jdbc.query("SELECT seq FROM canon.outbox WHERE NOT published AND event_type='TRIP' ORDER BY seq",rs -> {
            long seq=rs.getLong(1); externalActions.add(seq);
            canon.jdbc.update("UPDATE canon.outbox SET published=true WHERE seq=?",seq);
        });
    }
}
