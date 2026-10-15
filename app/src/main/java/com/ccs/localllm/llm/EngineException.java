package com.ccs.localllm.llm;

/** Failure reported by the native inference runtime, with an actionable reason. */
public final class EngineException extends Exception {

    private final ModelLoadFailure reason;

    public EngineException(ModelLoadFailure reason, String message) {
        super(message);
        this.reason = reason;
    }

    public EngineException(String message) {
        this(ModelLoadFailure.RUNTIME_ERROR, message);
    }

    public ModelLoadFailure reason() {
        return reason;
    }
}
