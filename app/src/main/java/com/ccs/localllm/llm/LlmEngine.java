package com.ccs.localllm.llm;

import com.ccs.localllm.llm.prompt.ReasoningEffort;
import com.ccs.localllm.llm.prompt.ReasoningSupport;

import java.io.File;

/**
 * Text generation runtime. Every method blocks and none may be called concurrently:
 * the implementation wraps a process-wide native context.
 */
public interface LlmEngine {

    boolean isLoaded();

    /**
     * Loads weights and creates a fresh inference context, replacing any previous model.
     *
     * @param projector the model's image and audio encoder, or {@code null}. A projector that
     *                  does not load leaves the model text-only instead of failing.
     */
    void load(File modelFile, File projector) throws EngineException;

    /** Which attachments the loaded model takes; never null. */
    MediaSupport mediaSupport();

    /** Tokens of context the runtime was created with. */
    int contextTokens();

    /** What the loaded model's chat template lets the user steer; never null. */
    ReasoningSupport reasoningSupport();

    /** Sets the sampling temperature, from the next token onwards. */
    void setTemperature(float temperature);

    /**
     * Chooses how much the model thinks. Takes effect from the next conversation the engine
     * is primed with, because the setting is rendered into the prompt.
     */
    void setReasoning(ReasoningEffort effort);

    /** Clears the conversation and seeds it with {@code systemPrompt}, which may be empty. */
    void resetConversation(String systemPrompt) throws EngineException;

    /**
     * Feeds a user turn and streams the answer into {@code sink} until it stops.
     *
     * @param media a JPEG or WAV file that belongs to the turn, or {@code null}.
     * @throws TurnRejectedException when the turn does not fit or its file is unusable.
     */
    void generate(String userPrompt, File media, int maxTokens, TokenSink sink)
            throws EngineException;

    /**
     * Makes a running {@link #resetConversation} or {@link #generate} give up at the next
     * opportunity. Unlike the other methods this one is meant for another thread; it stays in
     * effect until called with {@code false}.
     */
    void setInterrupted(boolean interrupted);

    /** Frees the model and context; safe to call when nothing is loaded. */
    void release();
}
