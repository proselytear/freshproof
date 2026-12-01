package dev.freshproof;

import dev.freshproof.demo.Modes;
import dev.freshproof.demo.ScenarioService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.lifecycle.Startables;
import static org.assertj.core.api.Assertions.assertThat;

@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("demo")
class ScenarioIntegrationTest {
    static final PostgreSQLContainer<?> postgres=new PostgreSQLContainer<>("postgres:17-alpine");
    static final KafkaContainer kafka=new KafkaContainer("apache/kafka-native:3.9.1");
    static final GenericContainer<?> redis=new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);
    static { Startables.deepStart(postgres,kafka,redis).join(); }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url",postgres::getJdbcUrl); r.add("spring.datasource.username",postgres::getUsername); r.add("spring.datasource.password",postgres::getPassword);
        r.add("spring.kafka.bootstrap-servers",kafka::getBootstrapServers); r.add("spring.data.redis.host",redis::getHost); r.add("spring.data.redis.port",() -> redis.getMappedPort(6379));
    }
    @Autowired ScenarioService scenarios;
    @Autowired TestRestTemplate http;
    @Autowired dev.freshproof.canon.CanonStore canon;
    @Autowired dev.freshproof.token.TokenService tokens;
    @Autowired dev.freshproof.token.TokenReads reads;
    @Autowired dev.freshproof.obligation.Obligations obligations;
    @Autowired dev.freshproof.cache.CardCache cache;
    @Autowired dev.freshproof.api.CardReader reader;
    @Autowired dev.freshproof.demo.DemoGate gate;
    @Autowired dev.freshproof.outbox.OutboxRelay relay;
    @Autowired dev.freshproof.consumer.PersonConsumer consumer;
    void repeated(String id,String expected) {
        for(int i=0;i<Integer.getInteger("race.repetitions",1);i++) assertThat(scenarios.run(id)).contains(expected);
    }
    @Test void S01() {
        assertThat(scenarios.run("S01")).contains("итог: версия доехала");
        assertThat(http.getForObject("/persons/42",String.class)).contains("\"revision\":41");
    }
    @Test void S02() { repeated("S02","проблема воспроизведена"); }
    @Test void S03() {
        for(int i=0;i<Integer.getInteger("race.repetitions",1);i++)
            assertThat(scenarios.run("S03")).contains("все режимы проверены");
    }
    @Test void S04() { assertThat(scenarios.run("S04")).contains("независимое правило обнаружило общий дефект"); }
    @Test void S05() { repeated("S05","обязательства обнаруживают пропуск"); }
    @Test void S06() { repeated("S06","обе политики проверены"); }
    @Test void S07() { repeated("S07","все пути соблюдают токен"); }
    @Test void S08() { assertThat(scenarios.run("S08")).contains("by-card нарушил"); }
    @Test void S09() {
        for(int i=0;i<Integer.getInteger("race.repetitions",1);i++) assertThat(scenarios.run("S09")).contains("guard проверен в обоих порядках");
    }
    @Test void S11() { assertThat(scenarios.run("S11")).contains("нагрузка и резерв проверены"); }
    @Test void S10() { assertThat(scenarios.run("S10")).contains("полнота источника выделена отдельно"); }
    @Test void S12() { assertThat(scenarios.run("S12")).contains("исходы и политика разделены"); }
    @Test void S13() { repeated("S13","проверка проверки выполнена"); }
    @Test void coverageUsesRegisteredScenarios() throws Exception {
        DocumentationTest.assertCoverage(java.nio.file.Files.readString(java.nio.file.Path.of("docs/COVERAGE.md")),new java.util.HashSet<>(scenarios.list()));
    }
    @Test void S14() { assertThat(scenarios.run("S14")).contains("контракты заполнены"); }
    @Test void confirmationFollowsCommittedProjectionAndFloor() {
        scenarios.run("S01");gate.hold("consumer.before-floor");
        var edit=canon.change(42,"phone","+1-202-555-0142");relay.flush();gate.awaitReached("consumer.before-floor");
        try {
            assertThat(obligations.status(edit.seq())).isEqualTo("OPEN");
            assertThat(cache.floor(42)).isEqualTo(41);
        } finally { gate.release("consumer.before-floor"); }
        consumer.awaitSeq(edit.seq());
        assertThat(cache.floor(42)).isEqualTo(42);
        assertThat(obligations.status(edit.seq())).isEqualTo("CONFIRMED");
    }
    @Test void floorAheadOfProjectionNeverReturnsLowerVersion() {
        scenarios.run("S01");cache.raiseFloor(42,100);cache.invalidate(42);
        assertThat(reader.read(42)).isNull();
        assertThat(cache.hitsBelowFloor()).isZero();
    }
    @Test void completedFrontierRespectsInFlightTransactionVisibility() throws Exception {
        scenarios.run("S01"); modes.automatic=false;canon.seed(43,0,"ACTIVE","поддержка");
        var olderXid = new java.util.concurrent.CountDownLatch(1);
        var firstNumber = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        try (var workers=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var laterNumber = workers.submit(() -> tx.execute(t -> {
                canon.jdbc.queryForObject("SELECT pg_current_xact_id()::text",String.class);
                canon.jdbc.execute("SET LOCAL application_name='freshproof-frontier-test'");
                olderXid.countDown();await(firstNumber);
                return canon.change(43,"phone","+1-202-555-0142");
            }));
            await(olderXid);
            var earlierNumber = workers.submit(() -> tx.execute(t -> {
                var event=canon.change(42,"phone","+1-202-555-0142");
                firstNumber.countDown();await(release);return event;
            }));
            try {
                await(firstNumber);
                long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
                while(!laterNumber.isDone() && System.nanoTime()<end && !frontierWriterBlocked()) Thread.onSpinWait();
                assertThat(laterNumber.isDone()).isFalse();
                assertThat(frontierWriterBlocked()).isTrue();
                assertThat(obligations.frontier()).isEqualTo(1041);
            } finally { release.countDown(); }
            var first=earlierNumber.get(5,java.util.concurrent.TimeUnit.SECONDS);
            var second=laterNumber.get(5,java.util.concurrent.TimeUnit.SECONDS);
            assertThat(first.seq()).isEqualTo(1042);assertThat(second.seq()).isEqualTo(1043);
            assertThat(obligations.frontier()).isEqualTo(1041);
            obligations.confirm(42,first.facts().revision());assertThat(obligations.frontier()).isEqualTo(1042);
            obligations.confirm(43,second.facts().revision());assertThat(obligations.frontier()).isEqualTo(1043);
        }
        tx.executeWithoutResult(t -> { canon.change(42,"phone","+1-202-555-0142");t.setRollbackOnly(); });
        assertThat(guard.approve(42,1,"frontier-trip").status()).isEqualTo("APPROVED");
        var afterGap=canon.change(42,"phone","+1-202-555-0142");
        obligations.confirm(42,afterGap.facts().revision());
        assertThat(obligations.frontier()).isEqualTo(afterGap.seq());
    }
    private boolean frontierWriterBlocked() {
        return Boolean.TRUE.equals(canon.jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM pg_stat_activity WHERE application_name='freshproof-frontier-test' AND cardinality(pg_blocking_pids(pid))>0)",Boolean.class));
    }
    private static void await(java.util.concurrent.CountDownLatch latch) {
        try { assertThat(latch.await(5,java.util.concurrent.TimeUnit.SECONDS)).isTrue(); }
        catch(InterruptedException e) { Thread.currentThread().interrupt();throw new IllegalStateException(e); }
    }
    @Test void tokenNeverReturnsOlderUnderParallelLoad() throws Exception {
        scenarios.run("S07");
        try(var workers=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var requests=new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for(int i=0;i<200;i++) {
                var accepted=canon.change(42,"phone","+1-202-555-0142").facts();
                requests.add(workers.submit(() -> {
                var reply=reads.read(42,tokens.issue(accepted));
                if(reply.card()!=null) assertThat(reply.card().revision()).isGreaterThanOrEqualTo(accepted.revision());
                else assertThat(reply.status()).isEqualTo("PENDING");
                }));
            }
            for(var request:requests) request.get(30,java.util.concurrent.TimeUnit.SECONDS);
        }
    }

    @Autowired dev.freshproof.projection.ProjectionStore projection;
    @Autowired dev.freshproof.demo.Modes modes;
    @Autowired dev.freshproof.demo.Faults faults;
    @Autowired dev.freshproof.guard.TripGuard guard;
    @Autowired dev.freshproof.demo.IncidentCheck incident;
    @Autowired io.micrometer.core.instrument.MeterRegistry metrics;
    @Autowired org.springframework.transaction.support.TransactionTemplate tx;
    @Autowired java.time.Clock clock;
    @Autowired org.springframework.kafka.config.KafkaListenerEndpointRegistry listeners;

    @Test void lostFloorRejectsDelayedSnapshot() throws Exception {
        scenarios.run("S01"); cache.invalidate(42);
        gate.hold("loader.after-projection-read");
        var late=java.util.concurrent.CompletableFuture.supplyAsync(() -> reader.read(42));
        try {
            gate.awaitReached("loader.after-projection-read");
            var edit=canon.change(42,"department","поддержка"); relay.flush();consumer.awaitSeq(edit.seq());
            assertThat(cache.floor(42)).isEqualTo(42);
            cache.loseFloor(42);
        } finally { gate.release("loader.after-projection-read"); }
        late.get(5,java.util.concurrent.TimeUnit.SECONDS);
        assertThat(cache.floor(42)).isEqualTo(42);
        assertThat(reader.read(42).revision()).isEqualTo(42);
    }

    @Test void lateConfirmationRecordsViolationOnce() {
        scenarios.run("S01");
        var edit=canon.change(42,"phone","+1-202-555-0142");
        double before=metrics.counter("obligation_violated").count();
        tx.executeWithoutResult(t -> {
            canon.jdbc.queryForList("SELECT seq FROM canon.delivery_obligation WHERE seq=? FOR UPDATE",edit.seq());
            ((dev.freshproof.demo.LabClock)clock).advance(java.time.Duration.ofSeconds(31));
            obligations.confirm(42,edit.facts().revision());
        });
        obligations.observe(); obligations.confirm(42,edit.facts().revision());
        assertThat(obligations.row(edit.seq()).get("violated_at")).isNotNull();
        assertThat(metrics.counter("obligation_violated").count()-before).isEqualTo(1);
    }

    @Test void stopPolicyBlocksFollowingRecordWithoutArmedGate() {
        scenarios.run("S01"); modes.automatic=false; modes.onFailure=Modes.FailurePolicy.STOP;
        canon.seed(43,0,"ACTIVE","поддержка");
        var failed=canon.change(42,"department","поддержка");faults.fail.add(failed.seq());
        var following=canon.change(43,"department","продажи");
        gate.hold("consumer.stopped");
        try {
            relay.flush(); gate.awaitReached("consumer.stopped");
            // The observation point is released while the policy keeps the partition stopped.
            gate.release("consumer.stopped");
            long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while(!listeners.getListenerContainer("persons").isContainerPaused() && System.nanoTime()<end) Thread.onSpinWait();
            assertThat(listeners.getListenerContainer("persons").isContainerPaused()).isTrue();
            ((dev.freshproof.demo.LabClock)clock).advance(java.time.Duration.ofSeconds(31));obligations.observe();
            assertThat(projection.read(43)).isNull();
            assertThat(obligations.status(following.seq())).isEqualTo("VIOLATED");
        } finally {
            http.postForEntity("/demo/faults/consumer/resume",null,String.class);
        }
        consumer.awaitSeq(following.seq());
        assertThat(projection.read(43).department()).isEqualTo("продажи");
    }

    @Test void unknownScenarioPreservesEpochAndData() {
        scenarios.run("S01"); var card=canon.read(42);String token=tokens.issue(card);
        var response=http.postForEntity("/demo/scenarios/S99",null,String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(404);
        assertThat(canon.read(42)).isEqualTo(card);
        assertThat(cache.floor(42)).isEqualTo(41);
        assertThat(reads.read(42,token).status()).isEqualTo("OK");
    }

    @Test void tripOwnerConflictReturns409WithoutAction() {
        scenarios.run("S01");canon.seed(43,1,"ACTIVE","поддержка");
        assertThat(guard.approve(42,1,"owner-a").status()).isEqualTo("APPROVED");
        var response=http.postForEntity("/trips/1/approve",java.util.Map.of("person",43,"commandId","owner-b"),String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getBody()).contains("trip_owner_conflict");
        assertThat(guard.find("owner-b")).isNull();
        assertThat(canon.jdbc.queryForObject("SELECT count(*) FROM canon.outbox WHERE event_type='TRIP'",Long.class)).isEqualTo(1);
    }

    @Test void incidentCheckTraversesHttp() {
        scenarios.run("S01");incident.capture(42,41,"продажи");
        double before=httpPersonRequests();
        assertThat(incident.check()).contains("исходное условие выполнено");
        assertThat(httpPersonRequests()).isGreaterThan(before);
    }
    private double httpPersonRequests() {
        return metrics.find("http.server.requests").tag("uri","/persons/{id}").timers().stream()
            .mapToDouble(io.micrometer.core.instrument.Timer::count).sum();
    }

    @Test void tokenPublicationRecoversFloorFromCurrentProjection() throws Exception {
        scenarios.run("S01"); modes.automatic=false;cache.invalidate(42);
        String token=tokens.issue(canon.read(42));gate.hold("token.before-publish");
        var late=java.util.concurrent.CompletableFuture.supplyAsync(() -> reads.read(42,token));
        try {
            gate.awaitReached("token.before-publish");
            var edit=canon.change(42,"department","поддержка");relay.flush();consumer.awaitSeq(edit.seq());
            cache.loseFloor(42);
        } finally { gate.release("token.before-publish"); }
        assertThat(late.get(5,java.util.concurrent.TimeUnit.SECONDS).status()).isEqualTo("OK");
        assertThat(cache.floor(42)).isEqualTo(42);assertThat(cache.get(42).revision()).isEqualTo(42);
    }
    @Test void concurrentFloorRecoveryAndMissingProjection() throws Exception {
        scenarios.run("S01");cache.loseFloor(42);
        try(var workers=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var requests=new java.util.ArrayList<java.util.concurrent.Future<?>>();
            for(int i=0;i<8;i++) requests.add(workers.submit(() -> assertThat(reader.read(42).revision()).isEqualTo(41)));
            for(var request:requests)request.get(5,java.util.concurrent.TimeUnit.SECONDS);
        }
        assertThat(cache.floor(42)).isEqualTo(41);
        assertThat(reader.read(999)).isNull();assertThat(cache.floor(999)).isNull();
    }
    @Test void observationAndDeadlineBoundaryDoNotDoubleCount() {
        scenarios.run("S01");modes.automatic=false;
        var edit=canon.change(42,"phone","+1-202-555-0142");double before=metrics.counter("obligation_violated").count();
        ((dev.freshproof.demo.LabClock)clock).advance(java.time.Duration.ofSeconds(30));
        obligations.confirm(42,edit.facts().revision());obligations.observe();
        assertThat(obligations.row(edit.seq()).get("violated_at")).isNull();
        assertThat(metrics.counter("obligation_violated").count()).isEqualTo(before);
        edit=canon.change(42,"phone","+1-202-555-0142");
        ((dev.freshproof.demo.LabClock)clock).advance(java.time.Duration.ofSeconds(31));
        obligations.observe();obligations.confirm(42,edit.facts().revision());obligations.observe();
        assertThat(obligations.row(edit.seq()).get("violated_at")).isNotNull();
        assertThat(metrics.counter("obligation_violated").count()-before).isEqualTo(1);
        var rollback=canon.change(42,"phone","+1-202-555-0142");
        ((dev.freshproof.demo.LabClock)clock).advance(java.time.Duration.ofSeconds(31));
        tx.executeWithoutResult(t -> {
            obligations.confirm(42,rollback.facts().revision());t.setRollbackOnly();
        });
        assertThat(metrics.counter("obligation_violated").count()-before).isEqualTo(1);
        obligations.observe();assertThat(metrics.counter("obligation_violated").count()-before).isEqualTo(2);
    }
    @Test void concurrentTripOwnersKeepOneDecisionAndAction() throws Exception {
        scenarios.run("S01");canon.seed(43,1,"ACTIVE","поддержка");
        try(var workers=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var a=workers.submit(() -> guard.approve(42,9,"concurrent-a"));
            var b=workers.submit(() -> guard.approve(43,9,"concurrent-b"));
            var replies=java.util.List.of(a.get(),b.get());
            assertThat(replies).extracting(dev.freshproof.guard.TripGuard.Reply::status).containsExactlyInAnyOrder("APPROVED","CONFLICT");
            var approved=replies.stream().filter(r -> r.decision()!=null).findFirst().orElseThrow().decision();
            assertThat(guard.approve(approved.person(),9,approved.commandId()).decision()).isEqualTo(approved);
            assertThat(canon.jdbc.queryForObject("SELECT count(*) FROM canon.decision WHERE trip_id=9",Long.class)).isEqualTo(1);
            assertThat(canon.jdbc.queryForObject("SELECT count(*) FROM canon.outbox WHERE event_type='TRIP'",Long.class)).isEqualTo(1);
        }
    }

    @Test void floorRecoveryUsesTokenDeadlineWhileProjectionLocked() throws Exception {
        scenarios.run("S01");cache.invalidate(42);cache.loseFloor(42);String token=tokens.issue(canon.read(42));
        try(var lock=projection.jdbc.getDataSource().getConnection()) {
            lock.setAutoCommit(false);
            try(var statement=lock.createStatement()) { statement.executeQuery("SELECT person_id FROM projection.person_card WHERE person_id=42 FOR UPDATE").close(); }
            long start=System.nanoTime();
            var reply=reads.read(42,token);
            assertThat(reply.status()).isEqualTo("PENDING");
            assertThat(reply.reason()).isEqualTo("verification_unavailable");
            assertThat(java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-start)).isLessThan(750);
            lock.rollback();
        }
        assertThat(reader.read(42).revision()).isEqualTo(41);
    }
}
