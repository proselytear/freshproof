package dev.freshproof.budget;

import dev.freshproof.demo.Modes;
import org.springframework.stereotype.Component;
import org.springframework.core.env.Environment;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
public class CanonBudget {
    private final Modes modes;
    private final MeterRegistry metrics;
    private final int defaultRate,defaultConcurrent;
    private int rate,concurrent,used,inFlight,peak;
    private long window=System.nanoTime();
    public long admitted,rejected;
    public CanonBudget(Modes modes,Environment env,MeterRegistry metrics) {
        this.modes=modes;this.metrics=metrics;
        defaultRate=env.getProperty("freshproof.budget.rate",Integer.class,200);
        defaultConcurrent=env.getProperty("freshproof.budget.concurrent",Integer.class,20); reset();
        metrics.gauge("canon_fallback_in_flight",this,b -> b.inFlight());
    }
    public synchronized void reset() { configure(defaultRate,defaultConcurrent); }
    public synchronized void configure(int rate,int concurrent) {
        if(inFlight!=0) throw new IllegalStateException("Cannot reset active budget");
        if(rate<1 || concurrent<1) throw new IllegalArgumentException("positive budget required");
        this.rate=rate;this.concurrent=concurrent;used=0;peak=0;admitted=0;rejected=0;window=System.nanoTime();
    }
    public synchronized int inFlight() { return inFlight; }
    public synchronized int peak() { return peak; }
    public synchronized AutoCloseable tryAcquire() {
        if(System.nanoTime()-window>=1_000_000_000L) { window=System.nanoTime();used=0; }
        boolean bounded=modes.budget != Modes.BudgetMode.NONE;
        if(bounded && (used>=rate || modes.budget == Modes.BudgetMode.RATE_AND_BULKHEAD && inFlight>=concurrent)) {
            rejected++;metrics.counter("canon_fallback_rejected").increment();return null;
        }
        used++;inFlight++;peak=Math.max(peak,inFlight);admitted++;
        metrics.counter("canon_fallback_requests").increment();notifyAll();
        AtomicBoolean closed=new AtomicBoolean();
        return () -> { synchronized(this) { if(closed.compareAndSet(false,true)) { inFlight--;notifyAll(); } } };
    }
    public synchronized void awaitInFlight(int target) {
        long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while(inFlight<target) {
            long left=end-System.nanoTime(); if(left<=0) throw new IllegalStateException("budget await timeout");
            try { java.util.concurrent.TimeUnit.NANOSECONDS.timedWait(this,left); } catch(InterruptedException e) { Thread.currentThread().interrupt();throw new IllegalStateException(e); }
        }
    }
    public synchronized void awaitIdle() {
        long end=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while(inFlight>0) {
            long left=end-System.nanoTime();if(left<=0) throw new IllegalStateException("active fallback did not finish");
            try { java.util.concurrent.TimeUnit.NANOSECONDS.timedWait(this,left); } catch(InterruptedException e) { Thread.currentThread().interrupt();throw new IllegalStateException(e); }
        }
    }
}
