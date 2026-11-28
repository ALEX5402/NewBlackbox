package top.niunaijun.blackbox.app;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** One terminal startup attempt per OS process. Failed guest initialization is not retryable in-place. */
public final class StartupGate {
    public enum State { NEW, QUEUED, RUNNING, SUCCEEDED, FAILED }

    private State state = State.NEW;
    private String identity;
    private Throwable failure;

    public synchronized boolean request(String requestedIdentity) {
        if (identity != null && !identity.equals(requestedIdentity)) {
            throw new IllegalStateException("A process cannot bind a different guest identity");
        }
        throwIfFailed();
        if (state != State.NEW) return false;
        identity = requestedIdentity;
        state = State.QUEUED;
        return true;
    }

    public synchronized boolean start() {
        throwIfFailed();
        if (state != State.QUEUED) return false;
        state = State.RUNNING;
        return true;
    }

    public synchronized boolean succeed() {
        if (state != State.RUNNING) return false;
        state = State.SUCCEEDED;
        notifyAll();
        return true;
    }

    public synchronized boolean fail(Throwable cause) {
        if (state == State.SUCCEEDED || state == State.FAILED) return false;
        failure = cause;
        state = State.FAILED;
        notifyAll();
        return true;
    }

    public synchronized void await(long timeoutMillis) throws InterruptedException {
        if (timeoutMillis <= 0) throw new IllegalArgumentException("timeoutMillis must be positive");
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
        while (state != State.SUCCEEDED && state != State.FAILED) {
            long remaining = deadline - System.nanoTime();
            if (remaining <= 0) {
                fail(new TimeoutException("Guest startup did not complete within " + timeoutMillis + " ms"));
                break;
            }
            TimeUnit.NANOSECONDS.timedWait(this, remaining);
        }
        throwIfFailed();
    }

    public synchronized void throwIfFailed() {
        if (state == State.FAILED) throw new StartupException(failure);
    }

    public synchronized State state() { return state; }

    public static final class StartupException extends RuntimeException {
        StartupException(Throwable cause) { super("Guest startup failed; a fresh process is required", cause); }
    }
}
