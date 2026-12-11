package com.restorexpro.backup;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Thread-safe pause, resume, and cancel controller for an active backup job.
 */
public class BackupExecutionHandle {

    private final AtomicBoolean paused = new AtomicBoolean(false);
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private final Object pauseLock = new Object();

    public void pause() {
        paused.set(true);
    }

    public void resume() {
        paused.set(false);
        synchronized (pauseLock) {
            pauseLock.notifyAll();
        }
    }

    public void cancel() {
        cancelled.set(true);
        resume();
    }

    public boolean isPaused() {
        return paused.get();
    }

    public boolean isCancelled() {
        return cancelled.get();
    }

    public void checkpoint() throws InterruptedException {
        if (cancelled.get() || Thread.currentThread().isInterrupted()) {
            throw new InterruptedException("Backup cancelled by user");
        }
        synchronized (pauseLock) {
            while (paused.get() && !cancelled.get()) {
                pauseLock.wait(250);
            }
        }
        if (cancelled.get()) {
            throw new InterruptedException("Backup cancelled by user");
        }
    }
}
