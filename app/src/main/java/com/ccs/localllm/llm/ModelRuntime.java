package com.ccs.localllm.llm;

import com.ccs.localllm.llm.prompt.ReasoningEffort;
import com.ccs.localllm.llm.prompt.ReasoningSupport;
import com.ccs.localllm.model.ChatSession;
import com.ccs.localllm.model.InstalledModel;

/**
 * Tracks which model is live and which conversation its context currently holds.
 *
 * <p>Loading weights and priming a conversation are expensive, so both are skipped when
 * the runtime already is in the requested state. Every method must run on the inference
 * executor.
 */
public final class ModelRuntime {

    private final LlmEngine engine;

    private volatile InstalledModel activeModel;
    private volatile long primedSessionId = ChatSession.NO_ID;

    public ModelRuntime(LlmEngine engine) {
        this.engine = engine;
    }

    public boolean isReady() {
        return engine.isLoaded();
    }

    /** The loaded model, or {@code null} when the runtime is idle. */
    public InstalledModel activeModel() {
        return activeModel;
    }

    public boolean isActive(String modelFileName) {
        return activeModel != null && activeModel.fileName().equals(modelFileName);
    }

    public void activate(InstalledModel model) throws EngineException {
        if (isActive(model.fileName()) && engine.isLoaded()) {
            return;
        }
        activeModel = null;
        primedSessionId = ChatSession.NO_ID;
        engine.load(model.file());
        activeModel = model;
    }

    public int contextTokens() {
        return engine.contextTokens();
    }

    public ReasoningSupport reasoningSupport() {
        return engine.reasoningSupport();
    }

    /** Sampling only, so the primed conversation stays valid. */
    public void applyTemperature(float temperature) {
        engine.setTemperature(temperature);
    }

    /** The next turn re-primes, because the effort is rendered into the prompt. */
    public void applyReasoning(ReasoningEffort effort) {
        engine.setReasoning(effort);
        primedSessionId = ChatSession.NO_ID;
    }

    public boolean isPrimedFor(long sessionId) {
        return engine.isLoaded() && primedSessionId == sessionId;
    }

    /** Rewinds the native context and seeds it with the conversation's system prompt. */
    public void prime(long sessionId, String systemPrompt) throws EngineException {
        primedSessionId = ChatSession.NO_ID;
        engine.resetConversation(systemPrompt);
        primedSessionId = sessionId;
    }

    public void generate(String userPrompt, int maxTokens, TokenSink sink) throws EngineException {
        engine.generate(userPrompt, maxTokens, sink);
    }

    /** Forces the next turn to re-prime, e.g. after the formatting style changed. */
    public void invalidateConversation() {
        primedSessionId = ChatSession.NO_ID;
    }

    public void release() {
        activeModel = null;
        primedSessionId = ChatSession.NO_ID;
        engine.release();
    }
}
