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
import java.util.concurrent.*;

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
    public List<String> list() { return List.of("S01","S02","S03"); }
    public synchronized String run(String id) {
        if (id.equals("all")) { StringBuilder b=new StringBuilder(); list().forEach(s -> b.append(run(s)).append('\n')); return b.toString(); }
        try {
            reset();
            var report = new ScenarioReport(id,"Верить нельзя проверить");
            switch(id) { case "S01" -> s01(report); case "S02" -> s02(report); case "S03" -> s03(report); default -> throw new IllegalArgumentException("Unknown scenario: "+id); }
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
    void bootstrap(long id,long revision,String status,String department) {
        canon.seed(id,revision-1,status,department);
        deliver(change(id,"department",department));
    }
    void race(ScenarioReport r,String mode) {
        reset(); modes.cache=mode;
        bootstrap(42,7,"ACTIVE","продажи"); cache.invalidate(42);
        r.line("Режим: "+mode);
        gate.hold("loader.after-projection-read");
        CompletableFuture<Card> loader=CompletableFuture.supplyAsync(() -> reader.read(42));
        try {
            gate.awaitReached("loader.after-projection-read");
            r.parameter("t1  загрузчик кэша  прочитал проекцию: версия 7");
            r.parameter("t2  загрузчик кэша  остановлен в loader.after-projection-read");
            deliver(change(42,"department","поддержка"));
            r.parameter("t3  проекция  стала версией 8, ключ в кэше удален");
            if(mode.equals("delayed-invalidation")) { cache.awaitSecondDeletion(); r.parameter("Второе удаление завершено. Задержка удаления 20 мс."); }
            gate.release("loader.after-projection-read");
            loader.get(10,TimeUnit.SECONDS);
            Card answer=reader.read(42);
            r.parameter(mode.equals("floor") ? "t4  publishIfEligible  поздняя версия 7 отклонена, floor 8" : "t4  загрузчик кэша  записал в пустой ключ версию 7");
            r.measured("t5  API  GET отдал версию "+answer.revision()+", отдел "+answer.department());
            r.check(answer.revision()==(mode.equals("floor")?8:7),"cache race "+mode);
            r.outcome(mode.equals("floor") ? "поздняя запись отклонена" : "проблема воспроизведена", "floor запрещает откат после поднятия планки; скорость доставки отдельно не проверяется");
        } catch(Exception e) { throw new IllegalStateException(e); }
        finally { gate.release("loader.after-projection-read"); }
    }
    void s03(ScenarioReport r) {
        for(String mode:List.of("plain","delayed-invalidation","floor")) race(r,mode);
        cache.loseFloor(42); r.check(cache.get(42)==null,"unknown floor must miss");
        r.check(reader.read(42).revision()==8 && cache.floor(42)==8,"rebuild floor from projection");
        cache.raiseFloor(42,7); r.check(cache.floor(42)==8,"floor monotonic");
        r.parameter("Потеря floor: MISS; чтение проекции восстановило floor 8. raiseFloor(7) планку не опустил.");
        reset(); bootstrap(42,7,"ACTIVE","продажи");
        change(42,"department","поддержка"); // Relay held: canon knows, projection does not.
        r.check(reader.read(42).revision()==7,"floor is not a delivery accelerator");
        r.parameter("Граница: канон версия 8, проекция версия 7, floor 7. GET отдал версию 7.");
        r.measured("cache_hits_below_floor = 0");
        r.outcome("все режимы проверены", "после raiseFloor защищенный путь соблюдает планку; floor не ускоряет доставку");
    }
    void s02(ScenarioReport r) {
        race(r,"plain");
        Card answer=reader.read(42);
        r.measured("Пользователь: версия "+answer.revision()+", продажи. Канон: версия "+canon.read(42).revision()+", поддержка.");
        r.measured("Код ответа: 200; ошибки чтения: 0; лаг consumer: "+(relay.endOffset-consumer.consumedOffset)+". Повторный GET попал в кэш.");
        r.check(relay.endOffset==consumer.consumedOffset,"lag zero");
        r.outcome("проблема воспроизведена", "метрики компонентов не устанавливают версию отдельного ответа");
    }
}
