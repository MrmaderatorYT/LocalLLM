package com.ccs.localllm.core;

/** Handle over work that the caller may abandon. */
public interface Cancellable {

    Cancellable NONE = new Cancellable() {
        @Override
        public void cancel() {
            // Nothing to cancel.
        }

        @Override
        public boolean isCancelled() {
            return false;
        }
    };

    void cancel();

    boolean isCancelled();
}
