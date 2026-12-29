package com.ccs.localllm.llm;

import com.arm.aichat.internal.InferenceEngineImpl;
import com.ccs.localllm.llm.prompt.ReasoningEffort;
import com.ccs.localllm.llm.prompt.ReasoningSupport;

import java.io.File;

/**
 * {@link LlmEngine} backed by the bundled llama.cpp JNI bridge.
 *
 * <p>The native side keeps model, context and sampler in process-wide globals, so this
 * class exists to make that single instance safe to use: it tracks whether anything is
 * loaded (the native {@code unload} would otherwise free dangling pointers twice) and it
 * treats an empty token as "incomplete UTF-8 sequence, keep going" rather than as the end
 * of the stream — the native bridge returns {@code null}, not {@code ""}, when it is done.
 *
 * <p>A failed load is diagnosed from the file itself, because the bridge only reports a
 * numeric code.
 */
public final class LlamaCppEngine implements LlmEngine {

    private static final int SUCCESS = 0;

    private final String nativeLibraryDir;
    private final int contextTokens;
    private final ModelFileDiagnostics diagnostics;

    private volatile InferenceEngineImpl nativeEngine;
    private volatile boolean loaded;
    private volatile ReasoningSupport reasoningSupport = ReasoningSupport.NONE;
    private volatile MediaSupport mediaSupport = MediaSupport.NONE;
    private volatile int allocatedContextTokens;

    public LlamaCppEngine(String nativeLibraryDir, int contextTokens) {
        this(nativeLibraryDir, contextTokens, new ModelFileDiagnostics());
    }

    LlamaCppEngine(String nativeLibraryDir, int contextTokens, ModelFileDiagnostics diagnostics) {
        this.nativeLibraryDir = nativeLibraryDir;
        this.contextTokens = contextTokens;
        this.diagnostics = diagnostics;
    }

    @Override
    public boolean isLoaded() {
        return loaded;
    }

    @Override
    public void load(File modelFile, File projector) throws EngineException {
        ModelLoadFailure fileProblem = diagnostics.diagnose(modelFile);
        if (fileProblem != null) {
            throw new EngineException(fileProblem, describe(fileProblem, modelFile));
        }
        release();
        InferenceEngineImpl engine = engine();
        if (engine.load(modelFile.getAbsolutePath()) != SUCCESS) {
            throw new EngineException(ModelLoadFailure.UNSUPPORTED_MODEL,
                    "llama.cpp refused " + modelFile.getName());
        }
        try {
            if (engine.prepare(contextTokens, pathOf(projector)) != SUCCESS) {
                throw new EngineException(ModelLoadFailure.CONTEXT_FAILED,
                        "Cannot create an inference context for " + modelFile.getName());
            }
        } catch (EngineException failure) {
            engine.unload();
            throw failure;
        }
        loaded = true;
        allocatedContextTokens = engine.contextSize();
        int media = engine.mediaSupport();
        mediaSupport = new MediaSupport((media & InferenceEngineImpl.MEDIA_VISION) != 0,
                (media & InferenceEngineImpl.MEDIA_AUDIO) != 0);
        // Both calls render the template, so they need the context that prepare() just created.
        reasoningSupport = ReasoningSupport.of(engine.supportsThinkingToggle(), engine.chatTemplate());
    }

    @Override
    public int contextTokens() {
        return loaded ? allocatedContextTokens : contextTokens;
    }

    @Override
    public MediaSupport mediaSupport() {
        return mediaSupport;
    }

    @Override
    public ReasoningSupport reasoningSupport() {
        return reasoningSupport;
    }

    @Override
    public void setTemperature(float temperature) {
        engine().setTemperature(temperature);
    }

    @Override
    public void setReasoning(ReasoningEffort effort) {
        engine().setReasoning(effort.isThinkingEnabled(), effort.templateValue());
    }

    @Override
    public void resetConversation(String systemPrompt) throws EngineException {
        requireLoaded();
        check(nativeEngine.processSystemPrompt(systemPrompt), "Failed to apply the system prompt");
    }

    @Override
    public void generate(String userPrompt, File media, int maxTokens, TokenSink sink)
            throws EngineException {
        requireLoaded();
        int result = media == null
                ? nativeEngine.processUserPrompt(userPrompt, maxTokens)
                : nativeEngine.processMediaPrompt(userPrompt, media.getAbsolutePath(), maxTokens);
        check(result, "Failed to process the prompt");
        while (!sink.isCancelled()) {
            String token = nativeEngine.generateNextToken();
            if (token == null) {
                return;
            }
            if (!token.isEmpty()) {
                sink.onToken(token);
            }
        }
    }

    @Override
    public void setInterrupted(boolean interrupted) {
        InferenceEngineImpl engine = nativeEngine;
        if (engine != null) {
            engine.setInterrupted(interrupted);
        }
    }

    @Override
    public void release() {
        if (!loaded) {
            return;
        }
        loaded = false;
        reasoningSupport = ReasoningSupport.NONE;
        mediaSupport = MediaSupport.NONE;
        nativeEngine.unload();
    }

    private InferenceEngineImpl engine() {
        if (nativeEngine == null) {
            nativeEngine = new InferenceEngineImpl(nativeLibraryDir);
        }
        return nativeEngine;
    }

    private void requireLoaded() throws EngineException {
        if (!loaded) {
            throw new EngineException("No model is loaded");
        }
    }

    private static void check(int result, String failure) throws EngineException {
        switch (result) {
            case InferenceEngineImpl.RESULT_OK:
                return;
            case InferenceEngineImpl.RESULT_CONTEXT_FULL:
                throw new TurnRejectedException(TurnRejectedException.Reason.CONTEXT_FULL);
            case InferenceEngineImpl.RESULT_MEDIA_UNREADABLE:
                throw new TurnRejectedException(TurnRejectedException.Reason.MEDIA_UNREADABLE);
            case InferenceEngineImpl.RESULT_MEDIA_UNSUPPORTED:
                throw new TurnRejectedException(TurnRejectedException.Reason.MEDIA_UNSUPPORTED);
            default:
                throw new EngineException(failure);
        }
    }

    private static String pathOf(File projector) {
        return projector == null ? "" : projector.getAbsolutePath();
    }

    private String describe(ModelLoadFailure failure, File modelFile) {
        return failure + " for " + modelFile.getName() + " (" + modelFile.length() + " bytes)";
    }
}
