package com.ccs.localllm.llm;

import com.ccs.localllm.core.AppExecutors;
import com.ccs.localllm.core.Callback;
import com.ccs.localllm.core.Cancellable;
import com.ccs.localllm.core.CancellationSignal;
import com.ccs.localllm.data.chat.ChatRepository;
import com.ccs.localllm.data.settings.AppSettings;
import com.ccs.localllm.llm.prompt.ReasoningEffort;
import com.ccs.localllm.llm.prompt.ReasoningSupport;
import com.ccs.localllm.llm.prompt.SystemPromptFactory;
import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.model.InstalledModel;
import com.ccs.localllm.model.MessageRole;

import java.util.List;

/**
 * The "send a message" use case: persists the turn, makes sure the runtime holds the
 * right conversation, streams the answer and stores it.
 *
 * <p>Everything runs on the inference executor; callbacks arrive on the main thread.
 */
public final class ConversationService {

    /** Optional hooks — implement only the stages a screen cares about. */
    public interface StreamCallback {

        default void onUserMessageStored(ChatMessage message) {
        }

        /**
         * The system prompt and history are being fed through the model. On a slow device
         * this is the longest stage by far, so it gets its own signal — without it the
         * screen looks idle for minutes.
         */
        default void onPreparingContext() {
        }

        default void onGenerationStarted() {
        }

        /** Full answer text produced so far. */
        default void onPartialResponse(String text) {
        }

        default void onCompleted(ChatMessage message) {
        }

        /** Cancelled before the model produced anything. */
        default void onStopped() {
        }

        default void onFailed(Throwable error) {
        }
    }

    private final AppExecutors executors;
    private final ChatRepository repository;
    private final ModelRuntime runtime;
    private final SystemPromptFactory promptFactory;
    private final AppSettings settings;

    public ConversationService(AppExecutors executors, ChatRepository repository,
                               ModelRuntime runtime, SystemPromptFactory promptFactory,
                               AppSettings settings) {
        this.executors = executors;
        this.repository = repository;
        this.runtime = runtime;
        this.promptFactory = promptFactory;
        this.settings = settings;
    }

    public boolean isReady() {
        return runtime.isReady();
    }

    public InstalledModel activeModel() {
        return runtime.activeModel();
    }

    /** What the loaded model lets the user steer about its thinking; never null. */
    public ReasoningSupport reasoningSupport() {
        return runtime.reasoningSupport();
    }

    /** Context the runtime holds, in tokens; sized from the device's memory at start-up. */
    public int contextTokens() {
        return runtime.contextTokens();
    }

    public void setReasoningEffort(ReasoningEffort effort) {
        settings.setReasoningEffort(effort);
        executors.inference().execute(() -> runtime.applyReasoning(effort));
    }

    public void setTemperature(float temperature) {
        settings.setTemperature(temperature);
        executors.inference().execute(() -> runtime.applyTemperature(temperature));
    }

    public void activateModel(InstalledModel model, Callback<InstalledModel> callback) {
        executors.inference().execute(() -> {
            try {
                runtime.activate(model);
                // A fresh native context starts at the template's own defaults.
                runtime.applyReasoning(
                        runtime.reasoningSupport().resolve(settings.reasoningEffort()));
                runtime.applyTemperature(settings.temperature());
                executors.postToMain(() -> callback.onSuccess(model));
            } catch (Exception error) {
                executors.postToMain(() -> callback.onError(error));
            }
        });
    }

    /** Drops the primed context so the next turn picks up a changed formatting style. */
    public void invalidateConversation() {
        runtime.invalidateConversation();
    }

    public void shutdown() {
        executors.inference().execute(runtime::release);
    }

    public Cancellable send(long sessionId, String userText, StreamCallback callback) {
        CancellationSignal signal = new CancellationSignal();
        executors.inference().execute(() -> stream(sessionId, userText, callback, signal));
        return signal;
    }

    /**
     * The user's turn is stored and shown first, so the bubble appears the moment the task
     * starts rather than after the context has been prepared. History is read before the
     * turn is appended, otherwise the recap would repeat the message that is about to be
     * sent as the prompt.
     */
    private void stream(long sessionId, String userText, StreamCallback callback,
                        CancellationSignal signal) {
        try {
            boolean needsContext = !runtime.isPrimedFor(sessionId);
            List<ChatMessage> priorTurns = needsContext ? repository.messagesOf(sessionId) : null;

            ChatMessage userMessage = repository.appendMessage(sessionId, MessageRole.USER, userText);
            post(() -> callback.onUserMessageStored(userMessage));

            if (needsContext) {
                post(callback::onPreparingContext);
                runtime.prime(sessionId, promptFactory.create(settings.responseStyle(), priorTurns));
            }
            post(callback::onGenerationStarted);

            String answer = generate(userText, callback, signal).trim();
            if (signal.isCancelled()) {
                // The native context holds an unterminated turn; force a re-prime next time.
                runtime.invalidateConversation();
            }
            if (answer.isEmpty()) {
                post(callback::onStopped);
                return;
            }
            ChatMessage reply = repository.appendMessage(sessionId, MessageRole.ASSISTANT, answer);
            post(() -> callback.onCompleted(reply));
        } catch (Exception error) {
            runtime.invalidateConversation();
            post(() -> callback.onFailed(error));
        }
    }

    private String generate(String userText, StreamCallback callback, CancellationSignal signal)
            throws EngineException {
        StringBuilder answer = new StringBuilder();
        runtime.generate(userText, responseTokens(), new TokenSink() {
            @Override
            public void onToken(String token) {
                answer.append(token);
                String snapshot = answer.toString();
                post(() -> callback.onPartialResponse(snapshot));
            }

            @Override
            public boolean isCancelled() {
                return signal.isCancelled();
            }
        });
        return answer.toString();
    }

    /**
     * The user's limit, never more than the loaded context can hold beside the prompt — a
     * setting stored while a roomier model was active must not overflow a smaller one.
     */
    private int responseTokens() {
        return Math.min(settings.maxResponseTokens(),
                AppSettings.responseTokenCap(runtime.contextTokens()));
    }

    private void post(Runnable delivery) {
        executors.postToMain(delivery);
    }
}
