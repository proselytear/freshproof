package dev.freshproof.demo;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
public class Modes {
    public volatile String cache, onFailure, readPolicy, approve, reference, budget, watermark;
    public volatile boolean automatic = true;
    private final Environment env;
    public Modes(Environment env) { this.env = env; reset(); }
    public void reset() {
        cache = env.getProperty("freshproof.cache.mode", "floor");
        onFailure = env.getProperty("freshproof.consumer.on-failure", "continue");
        readPolicy = env.getProperty("freshproof.read.policy", "projection-then-canon");
        approve = env.getProperty("freshproof.approve.mode", "guard");
        reference = env.getProperty("freshproof.reconcile.reference", "independent");
        budget = env.getProperty("freshproof.budget.mode", "rate-and-bulkhead");
        watermark = env.getProperty("freshproof.external.watermark", "off");
    }
}
