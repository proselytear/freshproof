package dev.freshproof.budget;

import dev.freshproof.demo.Faults;
import org.springframework.stereotype.Component;
import java.util.concurrent.*;

/** Explicit teaching model of a shared finite canon resource, enabled only by a demo fault. */
@Component
public class CanonWork {
    private final Semaphore slots=new Semaphore(3,true);
    private final Faults faults;
    private final Object monitor=new Object();
    private int active;
    private boolean commandWaiting;
    public CanonWork(Faults faults) { this.faults=faults; }
    public AutoCloseable enter(boolean command,long timeoutMs) throws InterruptedException,TimeoutException {
        if(!faults.contention) return () -> {};
        if(!slots.tryAcquire()) {
            if(command) synchronized(monitor) { commandWaiting=true;monitor.notifyAll(); }
            if(!slots.tryAcquire(timeoutMs,TimeUnit.MILLISECONDS)) throw new TimeoutException();
        }
        synchronized(monitor) { active++;monitor.notifyAll(); }
        return () -> { synchronized(monitor) { active--;slots.release();monitor.notifyAll(); } };
    }
    public void reset() { synchronized(monitor) { if(active!=0) throw new IllegalStateException("active canon work"); commandWaiting=false; } }
    public void awaitActive(int n) { await(() -> active>=n); }
    public void awaitCommandWaiting() { await(() -> commandWaiting); }
    private void await(java.util.function.BooleanSupplier ready) {
        synchronized(monitor) {
            long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            while(!ready.getAsBoolean()) {
                long left=end-System.nanoTime();if(left<=0) throw new IllegalStateException("canon work timeout");
                try { TimeUnit.NANOSECONDS.timedWait(monitor,left); } catch(InterruptedException e) { Thread.currentThread().interrupt();throw new IllegalStateException(e); }
            }
        }
    }
}
