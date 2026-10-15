package com.ccs.localllm.core;

/**
 * Result of a single asynchronous operation. Exactly one method is invoked,
 * always on the main thread.
 */
public interface Callback<T> {

    void onSuccess(T value);

    void onError(Throwable error);
}
