package dev.freshproof.demo;

import dev.freshproof.api.CardReader;
import dev.freshproof.cache.CardCache;
import dev.freshproof.canon.*;
import dev.freshproof.consumer.PersonConsumer;
import dev.freshproof.outbox.*;
import dev.freshproof.projection.ProjectionStore;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import java.time.*;
import java.util.*;

@Service @Profile({"demo","test"})
public class ScenarioService {
    final CanonStore canon;
    final ProjectionStore projection;
    final CardCache cache;
    final CardReader reader;
    final OutboxRelay relay;
    final PersonConsumer consumer;
    final Modes modes;
    final Faults faults;
    final DemoGate gate;
    final LabClock clock;
    public ScenarioService(CanonStore canon, ProjectionStore projection, CardCache cache, CardReader reader,
                           OutboxRelay relay, PersonConsumer consumer, Modes modes, Faults faults, DemoGate gate, Clock clock) {
        this.canon=canon; this.projection=projection; this.cache=cache; this.reader=reader; this.relay=relay;
        this.consumer=consumer; this.modes=modes; this.faults=faults; this.gate=gate; this.clock=(LabClock)clock;
    }
    public List<String> list() { return List.of("S01"); }
    public synchronized String run(String id) {
        if (id.equals("all")) { StringBuilder b=new StringBuilder(); list().forEach(s -> b.append(run(s)).append('\n')); return b.toString(); }
        try {
            reset();
            var report = new ScenarioReport(id,"Верить нельзя проверить");
            switch(id) { case "S01" -> s01(report); default -> throw new IllegalArgumentException("Unknown scenario: "+id); }
            return report.save();
        } finally { gate.releaseAll(); faults.reset(); modes.reset(); modes.automatic=true; }
    }
    void reset() {
        modes.automatic=false; gate.releaseAll();
        synchronized (relay) {
            canon.run=UUID.randomUUID().toString();
            canon.jdbc.execute("TRUNCATE canon.person,canon.employment,canon.assignment,canon.contact,canon.supplier_fact,canon.outbox,canon.delivery_obligation,canon.trip,canon.decision,canon.source_watermark,canon.blocked_key,canon.parked_event,canon.discrepancy,projection.person_card CASCADE");
            canon.jdbc.execute("ALTER SEQUENCE canon.outbox_seq RESTART WITH 1041");
        }
        cache.reset(); consumer.received.clear(); consumer.position=0; faults.reset(); modes.reset();
        clock.set(Instant.parse("2026-12-01T14:30:00Z"));
    }
    ChangeEvent change(long id, String field, String value) { return canon.change(id,field,value); }
    void deliver(ChangeEvent event) { relay.flush(); consumer.awaitSeq(event.seq()); }
    void s01(ScenarioReport r) {
        canon.seed(42,40,"ACTIVE","продажи");
        ChangeEvent e=change(42,"phone","+1-202-555-0141"); deliver(e);
        Card answer=reader.read(42);
        long outbox=canon.jdbc.queryForObject("SELECT revision FROM canon.outbox WHERE seq=?",Long.class,e.seq());
        r.parameter("Сотрудник 42. Телефон изменен. Ожидается версия 41.");
        r.measured("канон: версия "+canon.read(42).revision()+"; outbox: версия "+outbox+"; Kafka: версия "+consumer.received.get(e.seq()).facts().revision());
        r.measured("проекция: версия "+projection.read(42).revision()+"; кэш: версия "+cache.get(42).revision()+"; API: версия "+answer.revision());
        r.check(answer.revision()==41 && outbox==41 && projection.read(42).revision()==41 && cache.get(42).revision()==41,"same revision across pipeline");
        r.outcome("версия доехала через весь конвейер", "единая версия видна в ответе; полнота внешних источников отдельно не проверялась");
    }
}
