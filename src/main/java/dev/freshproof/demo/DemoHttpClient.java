package dev.freshproof.demo;

import dev.freshproof.canon.Card;
import dev.freshproof.config.Json;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;

@Component
@Profile({"demo", "test"})
public class DemoHttpClient {
    public record Response(int status, Card card) {}
    private final ServletWebServerApplicationContext web;
    private final Json json;
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();

    public DemoHttpClient(ServletWebServerApplicationContext web, Json json) {
        this.web = web;
        this.json = json;
    }

    public Response person(long id) {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + web.getWebServer().getPort() + "/persons/" + id))
            .timeout(Duration.ofSeconds(3)).GET().build();
        try {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            return new Response(response.statusCode(), response.statusCode() == 200 ? json.read(response.body(), Card.class) : null);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Demo HTTP interrupted", e);
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Demo HTTP failed", e);
        }
    }
}
