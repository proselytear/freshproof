package dev.freshproof.demo;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import java.util.Locale;

@Component
public class Modes {
    public enum CacheMode { PLAIN, DELAYED_INVALIDATION, FLOOR }
    public enum FailurePolicy { STOP, CONTINUE }
    public enum ReadPolicy { CACHE_ONLY, CANON_ALWAYS, PROJECTION_THEN_CANON, CANON_FIRST }
    public enum ApproveMode { GUARD, BY_CARD, CHECK_THEN_ACT }
    public enum ReferenceMode { INDEPENDENT, SAME_MAPPER }
    public enum BudgetMode { NONE, RATE_ONLY, RATE_AND_BULKHEAD }
    public enum WatermarkMode { OFF, REQUIRED }

    public volatile CacheMode cache;
    public volatile FailurePolicy onFailure;
    public volatile ReadPolicy readPolicy;
    public volatile ApproveMode approve;
    public volatile ReferenceMode reference;
    public volatile BudgetMode budget;
    public volatile WatermarkMode watermark;
    public volatile boolean automatic = true;
    private final Environment env;
    public Modes(Environment env) { this.env = env; reset(); }
    public void reset() {
        cache = parse(CacheMode.class, "freshproof.cache.mode", env.getProperty("freshproof.cache.mode", "floor"));
        onFailure = parse(FailurePolicy.class, "freshproof.consumer.on-failure", env.getProperty("freshproof.consumer.on-failure", "continue"));
        readPolicy = parse(ReadPolicy.class, "freshproof.read.policy", env.getProperty("freshproof.read.policy", "projection-then-canon"));
        approve = parse(ApproveMode.class, "freshproof.approve.mode", env.getProperty("freshproof.approve.mode", "guard"));
        reference = parse(ReferenceMode.class, "freshproof.reconcile.reference", env.getProperty("freshproof.reconcile.reference", "independent"));
        budget = parse(BudgetMode.class, "freshproof.budget.mode", env.getProperty("freshproof.budget.mode", "rate-and-bulkhead"));
        watermark = parse(WatermarkMode.class, "freshproof.external.watermark", env.getProperty("freshproof.external.watermark", "off"));
    }
    public static <T extends Enum<T>> T parse(Class<T> type, String property, String value) {
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT).replace('-', '_'));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid " + property + "=" + value, e);
        }
    }
}
