package dev.freshproof.token;

import java.util.concurrent.*;

public final class Deadline {
    private final long end;
    public Deadline(long millis) { end=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(millis); }
    public long remainingMs() { return Math.max(0,TimeUnit.NANOSECONDS.toMillis(end-System.nanoTime())); }
    public <T> T call(ExecutorService executor,Callable<T> action) throws Exception {
        long left=end-System.nanoTime(); if(left<=0) throw new TimeoutException();
        Future<T> f=executor.submit(action);
        try { return f.get(left,TimeUnit.NANOSECONDS); }
        catch(Exception e) { f.cancel(true); throw e; }
    }
}
