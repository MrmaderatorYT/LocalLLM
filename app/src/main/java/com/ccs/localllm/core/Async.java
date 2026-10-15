package com.ccs.localllm.core;

import java.util.concurrent.Callable;
import java.util.concurrent.Executor;

/**
 * Bridges blocking repository calls to the UI: runs {@code work} on a background
 * executor and delivers the outcome on the main thread, unless cancelled.
 */
public final class Async {

    private final AppExecutors executors;

    public Async(AppExecutors executors) {
        this.executors = executors;
    }

    public <T> Cancellable load(Callable<T> work, Callback<T> callback) {
        return run(executors.io(), work, callback);
    }

    public <T> Cancellable run(Executor executor, Callable<T> work, Callback<T> callback) {
        CancellationSignal signal = new CancellationSignal();
        executor.execute(() -> {
            try {
                T value = work.call();
                deliver(signal, () -> callback.onSuccess(value));
            } catch (Exception error) {
                deliver(signal, () -> callback.onError(error));
            }
        });
        return signal;
    }

    private void deliver(Cancellable signal, Runnable delivery) {
        if (signal.isCancelled()) {
            return;
        }
        executors.postToMain(() -> {
            if (!signal.isCancelled()) {
                delivery.run();
            }
        });
    }
}
