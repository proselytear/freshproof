package dev.freshproof.demo;

import org.springframework.stereotype.Component;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class Faults {
    public final Set<Long> skip = ConcurrentHashMap.newKeySet();
    public final Set<Long> fail = ConcurrentHashMap.newKeySet();
    public volatile boolean mapperBug, canonUnavailable, keyOrdering;
    public volatile long canonDelayMs;
    public volatile long cacheDelayMs;
    public volatile boolean contention;
    public void reset() { skip.clear(); fail.clear(); mapperBug = false; canonUnavailable = false; keyOrdering = false; canonDelayMs = 0; cacheDelayMs=0; contention=false; }
}
