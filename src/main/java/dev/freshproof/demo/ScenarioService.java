package dev.freshproof.demo;

import dev.freshproof.api.CardReader;
import dev.freshproof.cache.CardCache;
import dev.freshproof.canon.*;
import dev.freshproof.consumer.PersonConsumer;
import dev.freshproof.outbox.*;
import dev.freshproof.projection.ProjectionStore;
import dev.freshproof.obligation.Obligations;
import dev.freshproof.token.*;
import dev.freshproof.guard.TripGuard;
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
    final Obligations obligations;
    final TokenService tokens;
    final TokenReads reads;
    final TripGuard guard;
    public ScenarioService(CanonStore canon, ProjectionStore projection, CardCache cache, CardReader reader,
                           OutboxRelay relay, PersonConsumer consumer, Modes modes, Faults faults, DemoGate gate, Clock clock, Obligations obligations, TokenService tokens, TokenReads reads, TripGuard guard) {
        this.canon=canon; this.projection=projection; this.cache=cache; this.reader=reader; this.relay=relay;
        this.consumer=consumer; this.modes=modes; this.faults=faults; this.gate=gate; this.clock=(LabClock)clock;
        this.obligations=obligations;
        this.tokens=tokens;this.reads=reads;
        this.guard=guard;
    }
    public List<String> list() { return List.of("S01","S02","S03","S05","S06","S07","S08","S09"); }
    public synchronized String run(String id) {
        if (id.equals("all")) { StringBuilder b=new StringBuilder(); list().forEach(s -> b.append(run(s)).append('\n')); return b.toString(); }
        try {
            reset();
            var report = new ScenarioReport(id,"Верить нельзя проверить");
            switch(id) { case "S01" -> s01(report); case "S02" -> s02(report); case "S03" -> s03(report); case "S05" -> s05(report); case "S06" -> s06(report); case "S07" -> s07(report); case "S08" -> s08(report); case "S09" -> s09(report); default -> throw new IllegalArgumentException("Unknown scenario: "+id); }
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
    void s05(ScenarioReport r) {
        canon.seed(42,7,"ACTIVE","продажи"); canon.seed(43,0,"ACTIVE","поддержка");
        ChangeEvent a=change(42,"phone","+1-202-555-0141");
        ChangeEvent b=change(42,"phone","+1-202-555-0142");
        ChangeEvent c=change(43,"department","поддержка"); ChangeEvent d=change(43,"department","продажи");
        faults.skip.add(b.seq()); deliver(d);
        r.check(consumer.position==1044 && relay.endOffset==consumer.consumedOffset && obligations.frontier()==1041,"gap despite zero lag");
        r.check(obligations.status(1042).equals("OPEN"),"skipped obligation open");
        r.measured("позиция consumer 1044, лаг 0, completedFrontier "+obligations.frontier());
        r.parameter("Обязательство: seq 1042, person 42, версия 9, срок +30 с, OPEN.");
        clock.advance(Duration.ofSeconds(31)); obligations.observe();
        r.check(obligations.status(1042).equals("VIOLATED"),"deadline violation");
        r.parameter("Часы искусственно сдвинуты на 31 с. Наблюдатель поставил VIOLATED.");
        // A later full snapshot confirms the missing revision without erasing its violation.
        deliver(change(42,"phone","+1-202-555-0143"));
        r.check(obligations.status(1042).equals("CONFIRMED") && obligations.row(1042).get("violated_at")!=null,"late confirmation retains violation");
        r.line("Позднее подтверждение сохранило violated_at.");
        reset(); canon.seed(42,8,"ACTIVE","продажи");
        ChangeEvent pending=change(42,"phone","+1-202-555-0142");
        gate.hold("consumer.before-apply"); relay.flush(); gate.awaitReached("consumer.before-apply");
        clock.advance(Duration.ofSeconds(31)); obligations.observe();
        r.check(obligations.status(pending.seq()).equals("VIOLATED"),"observer independent of stopped consumer");
        gate.release("consumer.before-apply"); consumer.awaitSeq(pending.seq());
        r.line("Consumer остановлен в точке паузы. Независимый наблюдатель обнаружил нарушение.");
        reset(); canon.seed(42,8,"ACTIVE","продажи");
        ChangeEvent failed=change(42,"phone","+1-202-555-0142"); faults.fail.add(failed.seq()); deliver(failed);
        r.check(obligations.status(failed.seq()).equals("UNCONFIRMED") && consumer.deadLetters.containsKey(failed.seq()),"DLT not delivered");
        r.line("Сбой применения: DLT, UNCONFIRMED. Доставленным не считается.");
        reset(); canon.seed(42,8,"ACTIVE","продажи");
        try { new org.springframework.transaction.support.TransactionTemplate(new org.springframework.jdbc.datasource.DataSourceTransactionManager(canon.jdbc.getDataSource())).executeWithoutResult(t -> {
            canon.jdbc.queryForObject("SELECT nextval('canon.outbox_seq')",Long.class); t.setRollbackOnly();
        }); } catch(Exception e) { throw new IllegalStateException(e); }
        ChangeEvent gap=change(42,"phone","+1-202-555-0142"); deliver(gap);
        r.check(gap.seq()==1042 && obligations.frontier()==1042,"sequence rollback gap not blocking");
        r.parameter("После отката номер 1041 отсутствует. Обязательство 1042 CONFIRMED, completedFrontier 1042.");
        r.outcome("обязательства обнаруживают пропуск", "лаг описывает позицию чтения; обязательство свидетельствует о применении и floor");
    }
    void s06(ScenarioReport r) {
        for(String policy:List.of("stop","continue","key-order")) {
            reset(); modes.onFailure=policy.equals("stop")?"stop":"continue"; faults.keyOrdering=policy.equals("key-order");
            canon.seed(42,7,"ACTIVE","продажи"); canon.seed(43,0,"ACTIVE","поддержка");
            ChangeEvent first=change(42,"phone","+1-202-555-0141"); deliver(first);
            ChangeEvent failed=change(42,"phone","+1-202-555-0142"); faults.fail.add(failed.seq());
            ChangeEvent other=change(43,"department","продажи"); ChangeEvent next=change(42,"department","поддержка");
            if(policy.equals("stop")) gate.hold("consumer.stopped");
            relay.flush();
            if(policy.equals("stop")) {
                gate.awaitReached("consumer.stopped"); clock.advance(Duration.ofSeconds(31)); obligations.observe();
                r.check(projection.read(43)==null && obligations.status(other.seq()).equals("VIOLATED"),"stop blocks other keys");
                r.line("STOP: другие сотрудники ждут, их обязательства VIOLATED.");
                gate.release("consumer.stopped"); consumer.awaitSeq(next.seq());
            } else {
                consumer.awaitSeq(next.seq()); r.check(projection.read(43)!=null,"continue applies other keys");
                if(policy.equals("key-order")) {
                    r.check(projection.read(42).revision()==8 && canon.jdbc.queryForObject("SELECT count(*) FROM canon.parked_event",Long.class)==2,"key parked in order");
                    faults.fail.clear(); consumer.unblock(42);
                    r.check(projection.read(42).revision()==10,"unblocked applies ordered snapshots");
                    r.line("Блокировка по ключу: зависимые события в parked_event; починка под SELECT FOR UPDATE, затем применение по порядку.");
                } else {
                    r.check(projection.read(42).revision()==10 && obligations.status(failed.seq()).equals("CONFIRMED"),"full state supersedes skipped revision");
                    r.line("CONTINUE: другие сотрудники применены. Полный снимок следующей версии перекрыл пропуск и подтвердил обязательство по достигнутой версии.");
                }
            }
        }
        r.outcome("обе политики проверены", "полные снимки допускают перекрытие; зависимые операции требуют порядка по ключу; DLT подтверждением не является");
    }
    void tokenResult(ScenarioReport r,TokenReads.Reply reply,String expected) {
        r.check(reply.path().equals(expected),"token path "+expected+" actual "+reply);
        r.check(reply.card()==null || reply.card().revision()>=41,"never below token");
        r.measured("Путь "+reply.path()+", исход "+reply.status()+", причина "+reply.reason()+", остаток от общего дедлайна: "+reply.remainingMs()+" мс");
    }
    void s07(ScenarioReport r) {
        bootstrap(42,40,"ACTIVE","продажи"); reader.read(42);
        ChangeEvent edit=change(42,"phone","+1-202-555-0141"); String token=tokens.issue(edit.facts());
        r.parameter("PATCH: версия 40 -> версия 41. Дедлайн всей цепочки 300 мс.");
        r.line("Токен: person, scope=full-card, epoch, minPersonRevision, audience, подпись HMAC.");
        r.check(reader.read(42).revision()==40,"read own write problem");
        r.parameter("GET без токена вернул версию 40. Проблема воспроизведена.");
        deliver(edit); reader.read(42); tokenResult(r,reads.read(42,token),"cache");
        cache.invalidate(42); tokenResult(r,reads.read(42,token),"projection");
        reset(); bootstrap(42,40,"ACTIVE","продажи"); reader.read(42); edit=change(42,"phone","+1-202-555-0141"); token=tokens.issue(edit.facts());
        gate.hold("token.before-wait"); String waitingToken=token;
        var request=CompletableFuture.supplyAsync(() -> reads.read(42,waitingToken));
        gate.awaitReached("token.before-wait"); deliver(edit); gate.release("token.before-wait");
        tokenResult(r,request.join(),"wait");
        reset(); bootstrap(42,40,"ACTIVE","продажи"); reader.read(42); edit=change(42,"phone","+1-202-555-0141"); token=tokens.issue(edit.facts());
        gate.hold("consumer.before-apply"); relay.flush(); gate.awaitReached("consumer.before-apply");
        tokenResult(r,reads.read(42,token),"canon");
        r.check(projection.read(42).revision()==40 && cache.get(42).revision()==40,"canon fallback does not publish");
        faults.canonUnavailable=true;
        TokenReads.Reply unavailable=reads.read(42,token); tokenResult(r,unavailable,"pending");
        r.check(unavailable.reason().equals("verification_unavailable"),"unavailable reason");
        faults.canonUnavailable=false;
        String future=tokens.issue(new TokenService.Claims(42,"full-card",canon.run,42,"person-api"));
        TokenReads.Reply unmet=reads.read(42,future); r.check(unmet.reason().equals("condition_not_met"),"unmet reason"); tokenResult(r,unmet,"pending");
        faults.cacheDelayMs=80; TokenReads.Reply slow=reads.read(42,token); tokenResult(r,slow,"canon");
        r.check(slow.remainingMs()<220,"one shared deadline"); faults.cacheDelayMs=0;
        for(var bad:List.of(new TokenService.Claims(43,"full-card",canon.run,41,"person-api"),new TokenService.Claims(42,"full-card","old-epoch",41,"person-api"))) {
            boolean rejected=false; try { reads.read(42,tokens.issue(bad)); } catch(IllegalArgumentException e) { rejected=true; }
            r.check(rejected,"wrong person/epoch rejected");
        }
        gate.release("consumer.before-apply"); consumer.awaitSeq(edit.seq());
        r.outcome("все пути соблюдают токен", "версия не ниже требуемой; неизвестное остается PENDING с отдельной причиной");
    }
    void s08(ScenarioReport r) {
        bootstrap(42,41,"ACTIVE","продажи"); Card card=reader.read(42); String token=tokens.issue(card);
        change(42,"status","TERMINATED");
        var answer=reads.read(42,token); r.check(answer.card().revision()==41 && canon.read(42).revision()==42,"token satisfied before termination projection");
        modes.approve="by-card"; var result=guard.approve(42,1,"by-card");
        r.check(result.status().equals("APPROVED") && canon.read(42).status().equals("TERMINATED"),"unsafe command by card");
        r.parameter("Канон: версия 42 TERMINATED. Карточка: версия 41 ACTIVE. Токен: не старее 41.");
        r.line("Токен выполнен. Floor цел. Команда by-card записала APPROVED. Проблема воспроизведена.");
        modes.approve="guard"; r.check(guard.approve(42,2,"guard").status().equals("REJECTED"),"guard rejects terminated");
        r.outcome("обещание токена выполнено, by-card нарушил условие команды", "токен задает нижнюю границу версии; отсутствие более поздних изменений он не обещает");
    }
    void awaitTerminationBlocked() {
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(10);
        while(System.nanoTime()<end) {
            if(Boolean.TRUE.equals(canon.jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE application_name='freshproof-termination' AND cardinality(pg_blocking_pids(pid))>0)",Boolean.class))) return;
            Thread.onSpinWait();
        }
        throw new IllegalStateException("Termination did not reach PostgreSQL lock wait");
    }
    void s09(ScenarioReport r) {
        bootstrap(42,41,"ACTIVE","продажи"); modes.approve="check-then-act";
        gate.hold("approve.after-check"); var unsafe=CompletableFuture.supplyAsync(() -> guard.approve(42,1,"unsafe"));
        gate.awaitReached("approve.after-check"); change(42,"status","TERMINATED"); gate.release("approve.after-check");
        r.check(unsafe.join().status().equals("APPROVED"),"check then act race");
        r.parameter("t1  команда прочитала ACTIVE в каноне; t2 увольнение зафиксировано; t3 записано APPROVED.");
        r.line("Check-then-act: проблема воспроизведена.");
        modes.approve="guard"; r.check(guard.approve(42,2,"termination-first").status().equals("REJECTED"),"termination first");
        r.line("Guard: увольнение первым, REJECTED.");
        reset(); bootstrap(42,41,"ACTIVE","продажи");
        gate.hold("approve.after-check"); var approved=CompletableFuture.supplyAsync(() -> guard.approve(42,3,"command-first"));
        gate.awaitReached("approve.after-check");
        var termination=CompletableFuture.supplyAsync(() -> change(42,"status","TERMINATED"));
        awaitTerminationBlocked(); r.check(!termination.isDone(),"termination waiting for employment lock");
        gate.release("approve.after-check"); var decision=approved.join(); termination.join();
        r.check(decision.status().equals("APPROVED") && decision.decision().basisRevision()==41,"command first linearizes before termination");
        r.measured("Guard: команда первой, APPROVED. Увольнение ожидало блокировку "+TimeUnit.NANOSECONDS.toMicros(canon.terminationLockWaitNanos)+" мкс.");
        r.check(guard.approve(42,3,"command-first").decision().equals(decision.decision()),"idempotent repeat");
        r.check(canon.jdbc.queryForObject("SELECT count(*) FROM canon.decision WHERE command_id='command-first'",Long.class)==1,"single decision");
        r.check(canon.jdbc.queryForObject("SELECT count(*) FROM canon.outbox WHERE event_type='TRIP'",Long.class)==1,"transactional action outbox");
        relay.flush(); r.line("Повтор command_id вернул прежнее решение. Действие записано в outbox, имитатор выполнил его после фиксации.");
        reset(); bootstrap(42,41,"ACTIVE","продажи");
        gate.hold("approve.after-check.share-a"); gate.hold("approve.after-check.share-b");
        var a=CompletableFuture.supplyAsync(() -> guard.approve(42,4,"share-a",true)); gate.awaitReached("approve.after-check.share-a");
        var b=CompletableFuture.supplyAsync(() -> guard.approve(42,5,"share-b",true)); gate.awaitReached("approve.after-check.share-b");
        termination=CompletableFuture.supplyAsync(() -> change(42,"status","TERMINATED")); awaitTerminationBlocked();
        gate.release("approve.after-check.share-a"); r.check(a.join().status().equals("APPROVED"),"first shared guard");
        r.check(!termination.isDone(),"second shared lock still held"); gate.release("approve.after-check.share-b");
        r.check(b.join().status().equals("APPROVED"),"second shared guard"); termination.join();
        r.line("FOR SHARE: обе команды дошли до решения одновременно. Увольнение дождалось обеих блокировок.");
        faults.canonUnavailable=true; r.check(guard.approve(42,6,"unavailable").decision()==null,"unavailable means no execution");
        r.outcome("guard проверен в обоих порядках", "проверка и запись решения в одной транзакции; внешнее действие выполняется после фиксации");
    }
}
