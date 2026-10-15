package com.ccs.localllm.core;

import android.os.Handler;
import android.os.Looper;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Single place that owns the application's threads.
 *
 * <p>Three pools with different guarantees:
 * <ul>
 *     <li>{@link #io()} — network and database work, may run in parallel;</li>
 *     <li>{@link #inference()} — strictly serial, because the native llama.cpp
 *     context is a process-wide singleton and is not thread safe;</li>
 *     <li>{@link #main()} — the Android UI thread.</li>
 * </ul>
 */
public final class AppExecutors {

    private final ExecutorService io;
    private final ExecutorService inference;
    private final Executor main;

    public AppExecutors() {
        this(Executors.newFixedThreadPool(3, new NamedThreadFactory("llm-io")),
                Executors.newSingleThreadExecutor(new NamedThreadFactory("llm-inference")),
                new HandlerExecutor(new Handler(Looper.getMainLooper())));
    }

    AppExecutors(ExecutorService io, ExecutorService inference, Executor main) {
        this.io = io;
        this.inference = inference;
        this.main = main;
    }

    public ExecutorService io() {
        return io;
    }

    public ExecutorService inference() {
        return inference;
    }

    public Executor main() {
        return main;
    }

    public void postToMain(Runnable action) {
        main.execute(action);
    }

    private static final class HandlerExecutor implements Executor {

        private final Handler handler;

        HandlerExecutor(Handler handler) {
            this.handler = handler;
        }

        @Override
        public void execute(Runnable command) {
            if (Looper.myLooper() == handler.getLooper()) {
                command.run();
            } else {
                handler.post(command);
            }
        }
    }
}
