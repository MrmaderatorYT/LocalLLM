package com.arm.aichat.internal;

public class InferenceEngineImpl {
    static {
        System.loadLibrary("ai-chat");
    }

    public InferenceEngineImpl(String nativeLibDir) {
        init(nativeLibDir);
    }

    public native void init(String nativeLibDir);
    public native int load(String pathToModel);
    /** @param contextSize tokens of context to allocate; 0 uses the native default. */
    public native int prepare(int contextSize);
    public native String systemInfo();
    public native String benchModel(int pp, int tg, int pl, int nr);
    /**
     * @param enableThinking value of the template's {@code enable_thinking} variable.
     * @param effort         {@code reasoning_effort} template argument; empty keeps the default.
     */
    public native void setReasoning(boolean enableThinking, String effort);
    /** Sampling temperature; applies to the tokens that follow, no re-priming needed. */
    public native void setTemperature(float temperature);
    /** Source of the loaded model's chat template, or an empty string when none is prepared. */
    public native String chatTemplate();
    public native boolean supportsThinkingToggle();
    public native int processSystemPrompt(String prompt);
    public native int processUserPrompt(String message, int predictLength);
    public native String generateNextToken();
    public native void unload();
    public native void shutdown();
}
