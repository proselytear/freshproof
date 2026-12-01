package dev.freshproof;

import dev.freshproof.api.EndpointContracts;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.util.regex.*;
import static org.assertj.core.api.Assertions.assertThat;

class DocumentationTest {
    @Test void coverageReferencesExistingScenariosAndTests() throws Exception {
        String coverage=Files.readString(Path.of("docs/COVERAGE.md"));
        var scenarios = java.util.stream.IntStream.rangeClosed(1,14).mapToObj(i -> "S%02d".formatted(i)).collect(java.util.stream.Collectors.toSet());
        assertCoverage(coverage, scenarios);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> assertCoverage(coverage+" S99", scenarios))
            .isInstanceOf(AssertionError.class);
    }
    static void assertCoverage(String coverage, java.util.Set<String> scenarios) {
        Matcher matcher=Pattern.compile("S\\d{2}").matcher(coverage);
        java.util.Set<String> found=new java.util.HashSet<>();
        while(matcher.find()) { found.add(matcher.group());assertThat(scenarios).contains(matcher.group()); }
        assertThat(found).containsExactlyInAnyOrderElementsOf(scenarios);
        Matcher tests=Pattern.compile("ScenarioIntegrationTest\\.(\\w+)").matcher(coverage);
        var methods=java.util.Arrays.stream(ScenarioIntegrationTest.class.getDeclaredMethods())
            .filter(m -> m.isAnnotationPresent(Test.class)).map(java.lang.reflect.Method::getName).toList();
        while(tests.find()) assertThat(methods).contains(tests.group(1));
    }
    @Test void contractsHaveEveryFieldAndCoverApiMethods() {
        var contracts=new EndpointContracts().load();
        String actions=contracts.values().stream().map(c -> c.get("action").toString()).collect(java.util.stream.Collectors.joining("\n"));
        for(Class<?> type:java.util.List.of(dev.freshproof.api.PersonApi.class,dev.freshproof.api.TripApi.class)) {
            for(var method:type.getDeclaredMethods()) {
                var get=method.getAnnotation(org.springframework.web.bind.annotation.GetMapping.class);
                var patch=method.getAnnotation(org.springframework.web.bind.annotation.PatchMapping.class);
                var post=method.getAnnotation(org.springframework.web.bind.annotation.PostMapping.class);
                if(get!=null) for(String path:get.value()) assertThat(actions).contains("GET "+path);
                if(patch!=null) for(String path:patch.value()) assertThat(actions).contains("PATCH "+path);
                if(post!=null) for(String path:post.value()) assertThat(actions).contains("POST "+path);
            }
        }
        assertThat(contracts.values()).allSatisfy(c -> assertThat(c.keySet()).containsAll(EndpointContracts.FIELDS));
    }

    @Test void invalidModesFailDuringConfiguration() {
        for(String property: java.util.List.of("cache.mode","approve.mode","consumer.on-failure","read.policy","reconcile.reference","budget.mode","external.watermark")) {
            new org.springframework.boot.test.context.runner.ApplicationContextRunner()
                .withUserConfiguration(dev.freshproof.demo.Modes.class)
                .withPropertyValues("freshproof."+property+"=typo")
                .run(context -> assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(IllegalArgumentException.class)
                    .hasStackTraceContaining("freshproof."+property));
        }
    }

    @Test void comparisonRendersObservedVersionsAndEscapesHtml() {
        var report=new dev.freshproof.demo.ScenarioReport("S03","comparison");
        var card=new dev.freshproof.canon.Card(42,142,"epoch","ACTIVE","<отдел>","phone","STANDARD",java.time.Instant.EPOCH);
        report.comparison(new dev.freshproof.demo.CacheRaceExperiment.Result("floor",141,142,142L,dev.freshproof.cache.CardCache.Publication.REJECTED,card));
        assertThat(report.comparisonHtml()).contains("версию 141","версию 142","&lt;отдел&gt;","REJECTED").doesNotContain("версию 7","версию 8","<отдел>");
        assertThat(new dev.freshproof.demo.ScenarioReport("S03","empty").comparisonHtml()).doesNotContain("t1");
    }

    @Test void documentedModesAreAccepted() throws Exception {
        assertThat(new dev.freshproof.demo.Modes(new org.springframework.mock.env.MockEnvironment()).cache)
            .isEqualTo(dev.freshproof.demo.Modes.CacheMode.FLOOR);
        var values=java.util.Map.of(
            "cache.mode",java.util.List.of("plain","delayed-invalidation","floor"),
            "consumer.on-failure",java.util.List.of("stop","continue"),
            "read.policy",java.util.List.of("cache-only","canon-always","projection-then-canon","canon-first"),
            "approve.mode",java.util.List.of("guard","by-card","check-then-act"),
            "reconcile.reference",java.util.List.of("independent","same-mapper"),
            "budget.mode",java.util.List.of("none","rate-only","rate-and-bulkhead"),
            "external.watermark",java.util.List.of("off","required"));
        values.forEach((key,options) -> options.forEach(value ->
            new dev.freshproof.demo.Modes(new org.springframework.mock.env.MockEnvironment().withProperty("freshproof."+key,value))));
    }
}
