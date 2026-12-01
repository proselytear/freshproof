package dev.freshproof.budget;

import dev.freshproof.demo.Modes;
import org.springframework.stereotype.Component;

@Component
public class CanonBudget {
    private final Modes modes;
    public CanonBudget(Modes modes) { this.modes=modes; }
    public AutoCloseable tryAcquire() { return () -> {}; }
}
