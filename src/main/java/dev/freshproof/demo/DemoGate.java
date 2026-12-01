package dev.freshproof.demo;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import java.time.Duration;
import java.util.concurrent.*;

@Component
public class DemoGate {
    private record Gate(CountDownLatch reached, CountDownLatch released) {}
    private final ConcurrentMap<String, Gate> gates = new ConcurrentHashMap<>();
    private final boolean enabled;
    public DemoGate(Environment env) { enabled = env.matchesProfiles("demo", "test"); }
    public void hold(String name) {
        if (enabled && gates.putIfAbsent(name, new Gate(new CountDownLatch(1), new CountDownLatch(1))) != null)
            throw new IllegalStateException("Gate already held: " + name);
    }
    public void reach(String name) {
        Gate gate = gates.get(name);
        if (!enabled || gate == null) return;
        gate.reached.countDown();
        await(gate.released, name);
    }
    public void awaitReached(String name) {
        Gate g = gates.get(name);
        if (g == null) throw new IllegalStateException("Gate not held: " + name);
        await(g.reached, name);
    }
    private void await(CountDownLatch latch, String name) {
        try {
            if (!latch.await(Duration.ofSeconds(15).toMillis(), TimeUnit.MILLISECONDS))
                throw new IllegalStateException("Gate timeout: " + name);
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IllegalStateException(e); }
    }
    public void release(String name) { Gate g = gates.remove(name); if (g != null) g.released.countDown(); }
    public void releaseAll() { gates.keySet().forEach(this::release); }
}
