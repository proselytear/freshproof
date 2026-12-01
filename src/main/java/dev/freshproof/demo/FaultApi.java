package dev.freshproof.demo;

import dev.freshproof.cache.CardCache;
import dev.freshproof.consumer.PersonConsumer;
import dev.freshproof.external.ExternalSource;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;
import java.time.Duration;
import java.util.Map;

@RestController @Profile({"demo","test"}) @RequestMapping("/demo/faults")
public class FaultApi {
    private final Faults faults;
    private final DemoGate gate;
    private final CardCache cache;
    private final PersonConsumer consumer;
    private final ExternalSource external;
    public FaultApi(Faults faults,DemoGate gate,CardCache cache,PersonConsumer consumer,ExternalSource external) { this.faults=faults;this.gate=gate;this.cache=cache;this.consumer=consumer;this.external=external; }
    @PostMapping("/consumer/skip/{seq}") public void skip(@PathVariable long seq) { faults.skip.add(seq); }
    @PostMapping("/consumer/fail/{seq}") public void fail(@PathVariable long seq) { faults.fail.add(seq); }
    @PostMapping("/consumer/stop") public void stop() { gate.hold("consumer.before-apply");gate.hold("consumer.stopped"); }
    @PostMapping("/consumer/resume") public void resume() { gate.release("consumer.before-apply");gate.release("consumer.stopped"); }
    @PostMapping("/consumer/unblock/{person}") public void unblock(@PathVariable long person) { faults.fail.clear();consumer.unblock(person); }
    @PostMapping("/mapper/{enabled}") public void mapper(@PathVariable boolean enabled) { faults.mapperBug=enabled; }
    @PostMapping("/canon") public void canon(@RequestBody Map<String,Object> body) {
        faults.canonUnavailable=Boolean.TRUE.equals(body.get("unavailable"));
        faults.canonDelayMs=((Number)body.getOrDefault("delayMs",0)).longValue();
    }
    @PostMapping("/redis/lose-floor/{person}") public void floor(@PathVariable long person) { cache.loseFloor(person); }
    @PostMapping("/external/delay") public Object external(@RequestBody Map<String,Long> body) { return external.terminate(body.get("person"),Duration.ofMillis(body.get("delayMs"))); }
    @PostMapping("/reset") public void reset() { gate.releaseAll();faults.reset(); }
}
