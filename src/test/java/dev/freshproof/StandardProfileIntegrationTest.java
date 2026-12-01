package dev.freshproof;

import dev.freshproof.demo.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.context.ApplicationContext;
import static org.assertj.core.api.Assertions.assertThat;

@org.springframework.test.annotation.DirtiesContext(classMode=org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("standard")
class StandardProfileIntegrationTest {
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) { ScenarioIntegrationTest.properties(r); }
    @Autowired TestRestTemplate http;
    @Autowired ApplicationContext context;
    @Autowired DemoGate gate;
    @Test void demoEndpointsAreAbsent() {
        assertThat(context.getBeansOfType(DemoApi.class)).isEmpty();
        assertThat(context.getBeansOfType(FaultApi.class)).isEmpty();
        assertThat(context.getBeansOfType(ScenarioService.class)).isEmpty();
        assertThat(http.getForEntity("/demo/scenarios",String.class).getStatusCode().value()).isEqualTo(404);
        assertThat(http.postForEntity("/demo/faults/consumer/stop",null,String.class).getStatusCode().value()).isEqualTo(404);
        gate.hold("disabled");gate.reach("disabled");gate.release("disabled");
    }
}
