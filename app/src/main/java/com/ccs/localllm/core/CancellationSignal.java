package com.ccs.localllm.core;

import java.util.concurrent.atomic.AtomicBoolean;

/** Thread-safe one-way flag shared between a caller and its worker. */
public final class CancellationSignal implements Cancellable {

    private final AtomicBoolean cancelled = new AtomicBoolean(false);

    @Override
    public void cancel() {
        cancelled.set(true);
    }

    @Override
    public boolean isCancelled() {
        return cancelled.get();
    }
}
