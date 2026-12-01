package dev.freshproof;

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
    @Test void S01() {
        assertThat(scenarios.run("S01")).contains("итог: версия доехала");
        assertThat(http.getForObject("/persons/42",String.class)).contains("\"revision\":41");
    }
    @Test void S02() { assertThat(scenarios.run("S02")).contains("проблема воспроизведена"); }
    @Test void S03() {
        for(int i=0;i<Integer.getInteger("race.repetitions",1);i++)
            assertThat(scenarios.run("S03")).contains("все режимы проверены");
    }
    @Test void S04() { assertThat(scenarios.run("S04")).contains("независимое правило обнаружило общий дефект"); }
    @Test void S05() { assertThat(scenarios.run("S05")).contains("обязательства обнаруживают пропуск"); }
    @Test void S06() { assertThat(scenarios.run("S06")).contains("обе политики проверены"); }
    @Test void S07() { assertThat(scenarios.run("S07")).contains("все пути соблюдают токен"); }
    @Test void S08() { assertThat(scenarios.run("S08")).contains("by-card нарушил"); }
    @Test void S09() {
        for(int i=0;i<Integer.getInteger("race.repetitions",1);i++) assertThat(scenarios.run("S09")).contains("guard проверен в обоих порядках");
    }
    @Test void S11() { assertThat(scenarios.run("S11")).contains("нагрузка и резерв проверены"); }
    @Test void S10() { assertThat(scenarios.run("S10")).contains("полнота источника выделена отдельно"); }
    @Test void S12() { assertThat(scenarios.run("S12")).contains("исходы и политика разделены"); }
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
}
