package com.arm.aichat.internal;

public class InferenceEngineImpl {
    /** Result codes of the {@code process*} methods; anything else is a decoding failure. */
    public static final int RESULT_OK = 0;
    public static final int RESULT_CONTEXT_FULL = 3;
    public static final int RESULT_MEDIA_UNREADABLE = 4;
    public static final int RESULT_MEDIA_UNSUPPORTED = 5;

    /** Bits of {@link #mediaSupport()}. */
    public static final int MEDIA_VISION = 1;
    public static final int MEDIA_AUDIO = 2;

    static {
        System.loadLibrary("ai-chat");
    }

    public InferenceEngineImpl(String nativeLibDir) {
        init(nativeLibDir);
    }

    public native void init(String nativeLibDir);
    public native int load(String pathToModel);
    /**
     * @param contextSize   tokens of context to allocate; 0 uses the native default. A
     *                      multimodal model may get more, see {@link #contextSize()}.
     * @param projectorPath the model's {@code mmproj} file, or an empty string without one.
     */
    public native int prepare(int contextSize, String projectorPath);
    /** Tokens of context that were allocated; 0 when nothing is prepared. */
    public native int contextSize();
    /** What the loaded projector understands; 0 for a text-only model. */
    public native int mediaSupport();
    /** Abandons the prompt being processed. The only method that may be called concurrently. */
    public native void setInterrupted(boolean interrupted);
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
    /** @param mediaPath a JPEG, PNG or WAV file that goes in front of the message. */
    public native int processMediaPrompt(String message, String mediaPath, int predictLength);
    public native String generateNextToken();
    public native void unload();
    public native void shutdown();
}
