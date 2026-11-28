package top.niunaijun.blackbox.core.system;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** One attempt per reserved process. A failed attempt can never publish a late success. */
final class ProcessInitialization {
    private enum State { STARTING, READY, FAILED }

    private final CountDownLatch completion = new CountDownLatch(1);
    private volatile State state = State.STARTING;
    private volatile Throwable failure;

    synchronized boolean ready() {
        if (state != State.STARTING) return false;
        state = State.READY;
        completion.countDown();
        return true;
    }

    synchronized void fail(Throwable cause) {
        if (state == State.FAILED) return;
        failure = cause;
        state = State.FAILED;
        completion.countDown();
    }

    boolean await(long timeoutMillis) throws InterruptedException {
        return completion.await(timeoutMillis, TimeUnit.MILLISECONDS) && isReady();
    }

    boolean isReady() {
        return state == State.READY;
    }

    boolean isStarting() {
        return state == State.STARTING;
    }

    Throwable failure() {
        return failure;
    }
}
