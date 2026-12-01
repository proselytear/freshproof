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
import dev.freshproof.budget.*;
import org.springframework.core.env.Environment;
import dev.freshproof.reconcile.Reconciler;
import dev.freshproof.external.ExternalSource;
import dev.freshproof.api.EndpointContracts;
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
    final CanonBudget budget;
    final CanonWork work;
    final double scale;
    final Reconciler reconciler;
    final int reconcileRows;
    final ExternalSource external;
    final IncidentCheck incident;
    final EndpointContracts contracts;
    final org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext web;
    final dev.freshproof.config.Json json;
    final io.micrometer.core.instrument.MeterRegistry metrics;
    int lastHttpStatus;
    final java.net.http.HttpClient http=java.net.http.HttpClient.newHttpClient();
    public ScenarioService(CanonStore canon, ProjectionStore projection, CardCache cache, CardReader reader,
                           OutboxRelay relay, PersonConsumer consumer, Modes modes, Faults faults, DemoGate gate, Clock clock, Obligations obligations, TokenService tokens, TokenReads reads, TripGuard guard,CanonBudget budget,CanonWork work,Environment env,Reconciler reconciler,ExternalSource external,IncidentCheck incident,EndpointContracts contracts,org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext web,dev.freshproof.config.Json json,io.micrometer.core.instrument.MeterRegistry metrics) {
        this.canon=canon; this.projection=projection; this.cache=cache; this.reader=reader; this.relay=relay;
        this.consumer=consumer; this.modes=modes; this.faults=faults; this.gate=gate; this.clock=(LabClock)clock;
        this.obligations=obligations;
        this.tokens=tokens;this.reads=reads;
        this.guard=guard;
        this.budget=budget;this.work=work;this.scale=env.getProperty("freshproof.budget.scale",Double.class,0.1);
        this.reconciler=reconciler;this.reconcileRows=env.getProperty("freshproof.reconcile.rows",Integer.class,100000);
        this.external=external;
        this.incident=incident;this.contracts=contracts;this.web=web;this.json=json;this.metrics=metrics;
    }
    public List<String> list() { return java.util.stream.IntStream.rangeClosed(1,14).mapToObj(i -> "S%02d".formatted(i)).toList(); }
    public synchronized String run(String id) {
        if (id.equals("all")) { StringBuilder b=new StringBuilder(); list().forEach(s -> b.append(run(s)).append('\n')); return b.toString(); }
        try {
            reset();
            var report = new ScenarioReport(id,"Верить нельзя проверить");
            switch(id) { case "S01" -> s01(report); case "S02" -> s02(report); case "S03" -> s03(report); case "S04" -> s04(report); case "S05" -> s05(report); case "S06" -> s06(report); case "S07" -> s07(report); case "S08" -> s08(report); case "S09" -> s09(report); case "S10" -> s10(report); case "S11" -> s11(report); case "S12" -> s12(report); case "S13" -> s13(report); case "S14" -> s14(report); default -> throw new IllegalArgumentException("Unknown scenario: "+id); }
            return report.save();
        } finally { gate.releaseAll(); faults.reset(); modes.reset(); modes.automatic=true; }
    }
    void reset() {
        modes.automatic=false; gate.releaseAll();
        budget.awaitIdle(); work.reset(); budget.reset();
        external.reset();
        synchronized (relay) {
          synchronized(consumer.stateLock) {
            canon.run=UUID.randomUUID().toString();
            canon.jdbc.execute("TRUNCATE canon.person,canon.employment,canon.assignment,canon.contact,canon.supplier_fact,canon.outbox,canon.delivery_obligation,canon.trip,canon.decision,canon.source_watermark,canon.blocked_key,canon.parked_event,canon.discrepancy,projection.person_card CASCADE");
            canon.jdbc.execute("ALTER SEQUENCE canon.outbox_seq RESTART WITH 1041");
          }
        }
        cache.reset(); consumer.received.clear(); consumer.position=0; faults.reset(); modes.reset();
        clock.set(Instant.parse("2026-12-01T14:30:00Z"));
    }
    ChangeEvent change(long id, String field, String value) { return canon.change(id,field,value); }
    void deliver(ChangeEvent event) { relay.flush(); consumer.awaitSeq(event.seq()); }
    Card httpCard(long id) {
        try {
            var request=java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:"+web.getWebServer().getPort()+"/persons/"+id)).GET().build();
            var response=http.send(request,java.net.http.HttpResponse.BodyHandlers.ofString());lastHttpStatus=response.statusCode();
            if(lastHttpStatus!=200) throw new IllegalStateException("HTTP "+lastHttpStatus+": "+response.body());
            return json.read(response.body(),Card.class);
        } catch(Exception e) { throw new IllegalStateException(e); }
    }
    void s01(ScenarioReport r) {
        canon.seed(42,40,"ACTIVE","продажи");
        ChangeEvent e=change(42,"phone","+1-202-555-0141"); deliver(e);
        Card answer=httpCard(42);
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
            incident.capture(42,8,"поддержка");
            r.parameter("t3  проекция  стала версией 8, ключ в кэше удален");
            if(mode.equals("delayed-invalidation")) { cache.awaitSecondDeletion(); r.parameter("Второе удаление завершено. Задержка удаления 20 мс."); }
            gate.release("loader.after-projection-read");
            loader.get(10,TimeUnit.SECONDS);
            Card answer=httpCard(42);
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
        r.measured("cache_hits_below_floor = "+cache.hitsBelowFloor());
        r.check(cache.hitsBelowFloor()==0,"floor invariant");
        r.outcome("все режимы проверены", "после raiseFloor защищенный путь соблюдает планку; floor не ускоряет доставку");
    }
    void s02(ScenarioReport r) {
        double hitsBefore=metrics.counter("cache_hits").count(), missesBefore=metrics.counter("cache_misses").count();
        race(r,"plain");
        Card answer=httpCard(42);
        r.measured("Пользователь: версия "+answer.revision()+", продажи. Канон: версия "+canon.read(42).revision()+", поддержка.");
        double hits=metrics.counter("cache_hits").count()-hitsBefore, misses=metrics.counter("cache_misses").count()-missesBefore;
        r.measured("Код ответа: "+lastHttpStatus+"; ошибки этого GET: "+(lastHttpStatus>=500?1:0)+"; лаг consumer: "+(relay.endOffset-consumer.consumedOffset)+"; попадания кэша: "+hits+", промахи: "+misses);
        r.calculated("Доля попаданий этой серии: "+hits/(hits+misses));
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
        for(var bad:List.of(new TokenService.Claims(43,"full-card",canon.run,41,"person-api"),new TokenService.Claims(42,"full-card","old-epoch",41,"person-api"),new TokenService.Claims(42,"status-only",canon.run,41,"person-api"),new TokenService.Claims(42,"full-card",canon.run,41,"other-api"))) {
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
    void contention(ScenarioReport r,String mode) {
        reset(); bootstrap(42,41,"ACTIVE","продажи");
        budget.configure(20,2); modes.budget=mode; modes.readPolicy="canon-first"; faults.contention=true;
        String token=tokens.issue(canon.read(42)); gate.hold("canon.before-read");
        List<CompletableFuture<TokenReads.Reply>> requests=new ArrayList<>();
        for(int i=0;i<3;i++) requests.add(CompletableFuture.supplyAsync(() -> reads.read(42,token)));
        work.awaitActive(mode.equals("none")?3:2);
        long start=System.nanoTime(); var command=CompletableFuture.supplyAsync(() -> guard.approve(42,1,"load-command"));
        if(mode.equals("none")) {
            work.awaitCommandWaiting(); r.check(!command.isDone(),"unbounded fallback consumes shared resource");
            r.line("none: резервные чтения заняли общий ресурс. Команда ожидает.");
        } else {
            r.check(command.join().status().equals("APPROVED"),"command reserve available");
            r.line("rate-and-bulkhead: сверх бюджета PENDING сразу; резерв общего ресурса доступен команде.");
        }
        gate.release("canon.before-read"); r.check(command.join().status().equals("APPROVED"),"command finished");
        r.measured(mode+": время команды "+TimeUnit.NANOSECONDS.toMicros(System.nanoTime()-start)+" мкс; пик резервных чтений "+budget.peak());
        requests.forEach(CompletableFuture::join); budget.awaitIdle();
    }
    void loadProbe(ScenarioReport r,String mode,int missesInTen) {
        reset(); modes.budget=mode; int count=Math.max(10,(int)Math.round(1000*scale)); int rate=Math.max(1,(int)Math.round(200*scale));
        budget.configure(rate,Math.max(1,(int)Math.ceil(rate*0.1)));
        ChangeEvent last=null;
        for(int i=0;i<count;i++) { canon.seed(1000+i,39,"ACTIVE","продажи"); last=change(1000+i,"phone","+1-202-555-0140"); }
        deliver(last);
        for(int i=0;i<count;i++) reader.read(1000+i);
        List<String> issued=new ArrayList<>();
        int projectionGroup=missesInTen*6/10;
        for(int i=0;i<count;i++) {
            ChangeEvent edit=change(1000+i,"phone","+1-202-555-0141");
            if(i%10>=10-missesInTen+projectionGroup) faults.skip.add(edit.seq());
            issued.add(tokens.issue(edit.facts())); last=edit;
        }
        deliver(last);
        for(int i=0;i<count;i++) if(i%10<10-missesInTen) reader.read(1000+i);
        long started=System.nanoTime();
        List<CompletableFuture<TokenReads.Reply>> futures=new ArrayList<>();
        try(var scheduler=Executors.newScheduledThreadPool(2)) {
            for(int i=0;i<count;i++) {
                final int index=i; var f=new CompletableFuture<TokenReads.Reply>();futures.add(f);
                scheduler.schedule(() -> CompletableFuture.runAsync(() -> {
                    try { f.complete(reads.read(1000+index,issued.get(index))); } catch(Throwable e) { f.completeExceptionally(e); }
                }),i*1_000_000_000L/count,TimeUnit.NANOSECONDS);
            }
            CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
        }
        double seconds=(System.nanoTime()-started)/1e9;
        long misses=futures.stream().map(CompletableFuture::join).filter(x -> !x.path().equals("cache")).count();
        long projected=futures.stream().map(CompletableFuture::join).filter(x -> x.path().equals("projection") || x.path().equals("wait")).count();
        long pending=futures.stream().map(CompletableFuture::join).filter(x -> x.status().equals("PENDING")).count();
        double u=(double)misses/count,l=misses==0?0:(double)projected/misses;
        r.parameter("Генератор: scale="+scale+", q="+count+" RPS, C="+rate+" RPS, режим "+mode);
        r.measured(String.format(Locale.ROOT,"u=%.3f, l=%.3f, резервных чтений=%d, измеренная частота=%.2f RPS, PENDING=%d, длительность=%.3f с",u,l,budget.admitted,budget.admitted/seconds,pending,seconds));
        r.calculated(String.format(Locale.ROOT,"q*u*(1-l)=%.2f RPS при целевом q; при измеренном q: %.2f RPS",count*u*(1-l),count/seconds*u*(1-l)));
        for(var f:futures) { var x=f.join();r.check(x.card()==null || x.card().revision()>=41,"load respects token"); }
        if(mode.equals("rate-and-bulkhead")) r.check(budget.peak()<=Math.max(1,(int)Math.ceil(rate*0.1)),"bounded load");
    }
    void s11(ScenarioReport r) {
        r.parameter("q=1000 RPS, C=200 RPS. Нагрузка=q*u*(1-l), предел u=C/(q*(1-l)).");
        for(double l:new double[]{0,0.6,0}) {
            double limit=200.0/(1000*(1-l)); r.calculated(String.format(Locale.ROOT,"l=%.0f %%, предел u=%.0f %%",l*100,limit*100));
            r.check(Math.abs(limit-(l==0?0.2:0.5))<1e-9,"slide limits");
        }
        loadProbe(r,"none",5); loadProbe(r,"none",10); loadProbe(r,"rate-and-bulkhead",10);
        r.parameter("Учебная модель общего ресурса канона: 3 места; bulkhead резервных чтений: 2. Задержка управляется точкой паузы.");
        contention(r,"none"); contention(r,"rate-and-bulkhead");
        r.outcome("нагрузка и резерв проверены", "модель задает цену резервного чтения; измеренные скорости относятся к этому стенду");
    }
    void s12(ScenarioReport r) {
        bootstrap(42,40,"ACTIVE","продажи"); reader.read(42);
        String need=tokens.issue(new TokenService.Claims(42,"full-card",canon.run,41,"person-api")); modes.readPolicy="canon-first";
        faults.canonUnavailable=true; var unavailable=reads.read(42,need);
        faults.canonUnavailable=false; var unmet=reads.read(42,need);
        r.check(unavailable.reason().equals("verification_unavailable") && unmet.reason().equals("condition_not_met"),"distinct outcomes");
        r.line("Источник не ответил: verification_unavailable. Источник ответил версией ниже токена: condition_not_met. Счетчики разделены меткой reason.");
        deliver(change(42,"phone","+1-202-555-0141")); Card card=reader.read(42); String token=tokens.issue(card);
        faults.canonUnavailable=true; modes.readPolicy="projection-then-canon";
        r.check(guard.approve(42,1,"unavailable-command").decision()==null,"command not performed");
        r.check(reads.read(42,token).card().revision()==41,"own write can be read without canon");
        r.line("Голосование: карточка ACTIVE удовлетворяет токену. Канон не ответил. Своя правка читается, командировка не подтверждается.");
        modes.readPolicy="canon-first"; budget.configure(1,1);
        AutoCloseable occupied=budget.tryAcquire(); var overload=reads.read(42,token);
        try { occupied.close(); } catch(Exception e) { throw new IllegalStateException(e); }
        r.check(overload.status().equals("PENDING") && overload.reason().equals("verification_unavailable"),"no queue over budget");
        r.line("Политика перегрузки:");
        r.line("команда | отказ, действие не выполнено");
        r.line("чтение с токеном | нужная версия или PENDING");
        r.line("чтение без токена | ответ с версией и acceptedAt");
        r.check(reader.read(42).acceptedAt()!=null,"ordinary read has time");
        r.outcome("исходы и политика разделены", "свидетельство проверяется для выбранного действия; неизвестное не становится подтвержденным");
    }
    void s04(ScenarioReport r) {
        faults.mapperBug=true; bootstrap(77,12,"TERMINATED","продажи");
        r.check(canon.read(77).revision()==12 && projection.read(77).revision()==12 && projection.read(77).status().equals("ACTIVE"),"same revision different contents");
        r.parameter("Сотрудник 77: канон версия 12 TERMINATED, проекция версия 12 ACTIVE.");
        modes.reference="same-mapper"; r.check(reconciler.scan().mismatches()==0,"shared bug invisible");
        r.line("same-mapper: расхождений нет. Общий дефект воспроизведен.");
        modes.reference="independent"; r.check(reconciler.scan().mismatches()==1,"independent SQL detects mismatch");
        r.check(projection.read(77).status().equals("ACTIVE"),"reconcile does not repair");
        r.line("independent: расхождение найдено прямым SQL статуса. Проекция осталась прежней. Исправление отдельно.");
        change(77,"department","поддержка"); var deferred=reconciler.scan();
        r.check(deferred.deferred()==1 && deferred.mismatches()==0,"different revisions deferred");
        r.line("Версии различаются: запись отложена, расхождением не считается.");
        r.parameter("Цена полного обхода: N=10 млн карточек, скорость=5000 строк/с, окно=5 минут.");
        r.calculated("Чтений=2*N=20000000; длительность=4000 с = 66 мин 40 с; за 5 минут нужно ceil(20000000/300)=66667 строк/с.");
        reset();
        canon.jdbc.update("INSERT INTO canon.person SELECT i,1,?,? FROM generate_series(1000,?) i",canon.run,java.sql.Timestamp.from(clock.instant()),999+reconcileRows);
        canon.jdbc.execute("INSERT INTO canon.employment SELECT person_id,'ACTIVE' FROM canon.person");
        canon.jdbc.execute("INSERT INTO canon.assignment SELECT person_id,'продажи' FROM canon.person");
        canon.jdbc.execute("INSERT INTO canon.contact SELECT person_id,'+1-202-555-0142' FROM canon.person");
        canon.jdbc.execute("INSERT INTO canon.supplier_fact SELECT person_id,'STANDARD' FROM canon.person");
        var facts=canon.jdbc.query(CanonStore.CARD_SQL.replace(" WHERE p.person_id=?",""),(rs,n) -> new Card(rs.getLong(1),rs.getLong(2),rs.getString(3),rs.getString(4),rs.getString(5),rs.getString(6),rs.getString(7),rs.getTimestamp(8).toInstant()));
        consumer.seedBenchmark(facts);
        var summary=reconciler.scan(); r.check(summary.compared()==reconcileRows && summary.mismatches()==0,"benchmark covers configured volume");
        r.parameter("Объем стенда: "+reconcileRows+" карточек. Начальный снимок загружен consumer пакетно; транспорт в замер обхода не включен.");
        r.measured(String.format(Locale.ROOT,"Прочитано %d строк; длительность %.3f с; скорость %.0f строк/с",summary.reads(),summary.nanos()/1e9,summary.reads()/(summary.nanos()/1e9)));
        r.outcome("независимое правило обнаружило общий дефект", "сверка проверяет содержимое на равной версии; цена обхода измерена отдельно от доставки");
    }
    void s10(ScenarioReport r) {
        bootstrap(42,41,"ACTIVE","продажи");
        canon.seed(43,40,"ACTIVE","продажи"); canon.seed(44,40,"ACTIVE","продажи");
        external.terminate(43,Duration.ZERO); external.terminate(44,Duration.ZERO); external.deliverDue();
        external.terminate(42,Duration.ofMinutes(3));
        clock.advance(Duration.ofMinutes(2)); var reply=guard.approve(42,1,"external-delay");
        r.check(reply.status().equals("APPROVED") && reply.decision().basisRevision()==41 && reply.decision().contract().equals("CONTRACT_MET") && reply.decision().externalCompleteness().equals("NOT_CLAIMED"),"canon contract without external completeness");
        r.parameter("Время стенда, искусственный сдвиг: 17:30 событие; 17:32 guard записал APPROVED; канон версия 41 ACTIVE.");
        r.line("Два признака решения: CONTRACT_MET; EXTERNAL_COMPLETENESS_NOT_CLAIMED (external_completeness=NOT_CLAIMED).");
        r.measured("Получены все номера до "+external.delivered+". У поставщика уже существует событие "+external.supplied+". Последовательность полученных номеров полноту не доказывает.");
        clock.advance(Duration.ofMinutes(1)); external.deliverDue();
        r.check(canon.read(42).revision()==42 && canon.read(42).status().equals("TERMINATED") && guard.find("external-delay").needsReview(),"retrospective review");
        r.parameter("17:33 событие дошло. Канон версия 42 TERMINATED. Решение помечено needs_review.");
        reset(); bootstrap(42,41,"ACTIVE","продажи"); clock.advance(Duration.ofMinutes(2)); modes.watermark="required";
        external.watermark(clock.instant().minusSeconds(10)); var fresh=guard.approve(42,2,"fresh-watermark");
        r.check(fresh.status().equals("APPROVED") && fresh.decision().externalCompleteness().equals("CLAIMED_UP_TO") && fresh.decision().sourceCompleteUpTo()!=null,"fresh source completeness");
        r.parameter("Свежая отметка: возраст 10 с при пределе 30 с. Решение хранит CLAIMED_UP_TO и source_complete_up_to.");
        clock.advance(Duration.ofSeconds(31)); var stale=guard.approve(42,3,"stale-watermark");
        r.check(stale.decision()==null && stale.reason().equals("verification_unavailable"),"stale source denies execution");
        r.line("Отметка старше предела: verification_unavailable. Команда не выполнена.");
        r.outcome("полнота источника выделена отдельно", "guard подтверждает состояние канона; полноту до времени подтверждает свидетельство поставщика");
    }
    void s13(ScenarioReport r) {
        r.line("Общий дефект: S04, same-mapper. Воспроизведение использует тот же маппер и пропускает ошибку статуса.");
        faults.mapperBug=true; bootstrap(77,12,"TERMINATED","продажи"); modes.reference="same-mapper";
        r.check(reconciler.scan().mismatches()==0,"shared verifier bug"); modes.reference="independent";
        r.check(reconciler.scan().mismatches()==1,"independent verifier detects");
        for(String mode:List.of("rate-only","rate-and-bulkhead")) {
            reset();bootstrap(42,41,"ACTIVE","продажи");modes.readPolicy="canon-first";modes.budget=mode;budget.configure(100,2);
            gate.hold("canon.before-read");String token=tokens.issue(canon.read(42));
            List<CompletableFuture<TokenReads.Reply>> requests=new ArrayList<>();
            for(int i=0;i<10;i++) requests.add(CompletableFuture.supplyAsync(() -> reads.read(42,token)));
            budget.awaitInFlight(mode.equals("rate-only")?10:2);
            r.measured(mode+": запросов в работе "+budget.inFlight()+", пик "+budget.peak());
            if(mode.equals("rate-only")) r.check(budget.peak()==10,"rate alone leaves hidden work");
            else r.check(budget.peak()<=2,"bulkhead bounds work");
            gate.release("canon.before-read"); requests.forEach(CompletableFuture::join);budget.awaitIdle();
        }
        r.parameter("Резервные чтения остановлены точкой паузы. Частота не превышает 100 запросов/с; ограничение работы bulkhead=2.");
        race(r,"plain"); r.check(relay.endOffset==consumer.consumedOffset,"false recovery lag zero");
        String check=incident.check();r.line(check);r.check(check.contains("условие не выполнено"),"components healthy is not recovery");
        modes.cache="floor";cache.raiseFloor(42,8);
        check=incident.check();r.line(check);r.check(check.contains("условие выполнено"),"repeat original request closes incident");
        r.outcome("проверка проверки выполнена", "закрытие инцидента подтверждено повтором исходного запроса и его условия");
    }
    void s14(ScenarioReport r) {
        for(var entry:contracts.load().entrySet()) {
            r.line("Контракт "+entry.getKey());
            var evidence=entry.getKey().equals("approve-trip.yaml")?Map.of("action","S08 S09","claim","S09 S10","data","S09","evidence","S09","without_evidence","S10 S12","budget","S11","owner","S14"):
                entry.getKey().equals("ordinary-card.yaml")?Map.of("action","S01","claim","S05","data","S01","evidence","S01 S05","without_evidence","S02 S03","budget","S11","owner","S14"):
                Map.of("action","S01 S07","claim","S07","data","S07","evidence","S07","without_evidence","S07 S12","budget","S07 S11 S13","owner","S14");
            for(String field:EndpointContracts.FIELDS) r.line(field+": "+entry.getValue().get(field)+" | свидетельство: "+evidence.get(field));
        }
        r.outcome("контракты заполнены", "каждое действие имеет утверждение, данные, свидетельство, поведение без него, бюджет и владельца");
    }
}
