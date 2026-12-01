package dev.freshproof;

import dev.freshproof.api.EndpointContracts;
import org.junit.jupiter.api.Test;
import java.nio.file.*;
import java.util.regex.*;
import static org.assertj.core.api.Assertions.assertThat;

class DocumentationTest {
    @Test void coverageReferencesExistingScenariosAndTests() throws Exception {
        String coverage=Files.readString(Path.of("docs/COVERAGE.md"));
        String scenarios=Files.readString(Path.of("src/main/java/dev/freshproof/demo/ScenarioService.java"));
        String tests=Files.readString(Path.of("src/test/java/dev/freshproof/ScenarioIntegrationTest.java"));
        Matcher m=Pattern.compile("S\\d{2}").matcher(coverage);
        java.util.Set<String> found=new java.util.HashSet<>();
        while(m.find()) {
            String id=m.group();found.add(id);
            assertThat(scenarios).contains("case \""+id+"\"");
            assertThat(tests).contains("void "+id+"()");
        }
        assertThat(found).hasSize(14);
        Matcher named=Pattern.compile("ScenarioIntegrationTest\\.(\\w+)").matcher(coverage);
        while(named.find()) assertThat(tests).contains("void "+named.group(1)+"()");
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
}
