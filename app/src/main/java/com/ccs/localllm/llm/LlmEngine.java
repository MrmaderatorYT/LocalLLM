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

    /** Loads weights and creates a fresh inference context, replacing any previous model. */
    void load(File modelFile) throws EngineException;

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

    /** Clears the conversation and seeds it with {@code systemPrompt}. */
    void resetConversation(String systemPrompt) throws EngineException;

    /** Feeds a user turn and streams the answer into {@code sink} until it stops. */
    void generate(String userPrompt, int maxTokens, TokenSink sink) throws EngineException;

    /** Frees the model and context; safe to call when nothing is loaded. */
    void release();
}
