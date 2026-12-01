package dev.freshproof.demo;

import java.time.*;
import java.util.concurrent.atomic.AtomicReference;

public final class LabClock extends Clock {
    private final AtomicReference<Instant> value = new AtomicReference<>(Instant.parse("2026-12-01T14:30:00Z"));
    public void set(Instant instant) { value.set(instant); }
    public void advance(Duration duration) { value.updateAndGet(v -> v.plus(duration)); }
    @Override public ZoneId getZone() { return ZoneOffset.UTC; }
    @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant(), zone); }
    @Override public Instant instant() { return value.get(); }
}
