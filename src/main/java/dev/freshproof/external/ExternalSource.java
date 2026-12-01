package dev.freshproof.external;

import dev.freshproof.canon.CanonStore;
import dev.freshproof.demo.*;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;
import java.time.*;
import java.sql.Timestamp;
import java.util.*;

@Component
public class ExternalSource {
    public record Event(long number,long person,Instant occurredAt,Instant dueAt) {}
    private final CanonStore canon;
    private final Clock clock;
    private final DemoGate gate;
    private final Modes modes;
    private final List<Event> pending=new ArrayList<>();
    public volatile long supplied,delivered;
    public ExternalSource(CanonStore canon,Clock clock,DemoGate gate,Modes modes) { this.canon=canon;this.clock=clock;this.gate=gate;this.modes=modes; }
    public synchronized Event terminate(long person,Duration delay) {
        Event e=new Event(++supplied,person,clock.instant(),clock.instant().plus(delay));pending.add(e);return e;
    }
    @Scheduled(fixedDelay=200) public void tick() { if(modes.automatic) deliverDue(); }
    public synchronized void deliverDue() {
        for(var e:List.copyOf(pending)) if(!e.dueAt().isAfter(clock.instant())) {
            gate.reach("external.before-deliver");
            canon.change(e.person(),"status","TERMINATED");
            canon.jdbc.update("UPDATE canon.decision SET needs_review=true WHERE person_id=? AND decided_at>=? AND decided_at<? AND result='APPROVED'",e.person(),Timestamp.from(e.occurredAt()),Timestamp.from(clock.instant()));
            delivered=e.number();pending.remove(e);
        }
    }
    public synchronized void watermark(Instant completeUpTo) {
        if(pending.stream().anyMatch(e -> !e.occurredAt().isAfter(completeUpTo))) throw new IllegalArgumentException("source_has_undelivered_events");
        canon.jdbc.update("""
            INSERT INTO canon.source_watermark VALUES ('employment',?,?) ON CONFLICT(source)
            DO UPDATE SET complete_up_to=EXCLUDED.complete_up_to,received_at=EXCLUDED.received_at
            WHERE canon.source_watermark.complete_up_to <= EXCLUDED.complete_up_to
            """,Timestamp.from(completeUpTo),Timestamp.from(clock.instant()));
    }
    public synchronized void reset() { pending.clear();supplied=0;delivered=0; }
}
