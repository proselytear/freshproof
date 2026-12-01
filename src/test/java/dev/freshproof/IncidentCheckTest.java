package dev.freshproof;

import dev.freshproof.canon.Card;
import dev.freshproof.demo.DemoHttpClient;
import dev.freshproof.demo.IncidentCheck;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class IncidentCheckTest {
    @Test void httpAndDecodingFailuresClearPreviousSuccess() {
        var http = mock(DemoHttpClient.class);
        var metrics = new SimpleMeterRegistry();
        var check = new IncidentCheck(http, metrics);
        check.capture(42, 8, "поддержка");
        var card = new Card(42, 8, "epoch", "ACTIVE", "поддержка", "phone", "STANDARD", Instant.EPOCH);
        when(http.person(42)).thenReturn(new DemoHttpClient.Response(200, card));
        assertThat(check.check()).contains("исходное условие выполнено");
        assertThat(metrics.get("incident_original_condition_met").gauge().value()).isEqualTo(1);
        when(http.person(42)).thenReturn(new DemoHttpClient.Response(503, null));
        assertThat(check.check()).contains("условие не выполнено", "HTTP 503");
        assertThat(metrics.get("incident_original_condition_met").gauge().value()).isZero();
        when(http.person(42)).thenThrow(new IllegalArgumentException("bad JSON"));
        assertThat(check.check()).contains("условие не выполнено");
        assertThat(metrics.get("incident_original_condition_met").gauge().value()).isZero();
    }
}
