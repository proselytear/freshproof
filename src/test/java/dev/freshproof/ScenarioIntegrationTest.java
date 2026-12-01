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
    @Test void S01() {
        assertThat(scenarios.run("S01")).contains("итог: версия доехала");
        assertThat(http.getForObject("/persons/42",String.class)).contains("\"revision\":41");
    }
    @Test void S02() { assertThat(scenarios.run("S02")).contains("проблема воспроизведена"); }
    @Test void S03() {
        for(int i=0;i<Integer.getInteger("race.repetitions",1);i++)
            assertThat(scenarios.run("S03")).contains("все режимы проверены");
    }
    @Test void S05() { assertThat(scenarios.run("S05")).contains("обязательства обнаруживают пропуск"); }
    @Test void S06() { assertThat(scenarios.run("S06")).contains("обе политики проверены"); }
}
