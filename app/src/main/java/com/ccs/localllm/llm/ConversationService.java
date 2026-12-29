package com.ccs.localllm.llm;

import com.ccs.localllm.core.AppExecutors;
import com.ccs.localllm.core.Callback;
import com.ccs.localllm.core.Cancellable;
import com.ccs.localllm.core.CancellationSignal;
import com.ccs.localllm.data.chat.ChatRepository;
import com.ccs.localllm.data.settings.AppSettings;
import com.ccs.localllm.llm.prompt.ModelSpecialty;
import com.ccs.localllm.llm.prompt.ReasoningEffort;
import com.ccs.localllm.llm.prompt.ReasoningSupport;
import com.ccs.localllm.llm.prompt.SystemPromptFactory;
import com.ccs.localllm.model.Attachment;
import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.model.InstalledModel;
import com.ccs.localllm.model.MessageRole;
import com.ccs.localllm.model.UserTurn;

import java.io.File;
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

        /** The model is looking at the photo or listening to the recording of this turn. */
        default void onReadingAttachment(Attachment attachment) {
        }

        /** Full answer text produced so far. */
        default void onPartialResponse(String text) {
        }

        default void onCompleted(ChatMessage message) {
        }

        /** Cancelled before the model produced anything. */
        default void onStopped() {
        }

        /** The model finished without saying anything, for example about a silent recording. */
        default void onEmptyAnswer() {
        }

        default void onFailed(Throwable error) {
        }
    }

    private final AppExecutors executors;
    private final ChatRepository repository;
    private final ModelRuntime runtime;
    private final TurnGenerator generator;
    private final AppSettings settings;

    /** @param workDirectory scratch space for pieces of long recordings. */
    public ConversationService(AppExecutors executors, ChatRepository repository,
                               ModelRuntime runtime, SystemPromptFactory promptFactory,
                               File workDirectory, AppSettings settings) {
        this.executors = executors;
        this.repository = repository;
        this.runtime = runtime;
        this.generator = new TurnGenerator(runtime, promptFactory, workDirectory);
        this.settings = settings;
    }

    public boolean isReady() {
        return runtime.isReady();
    }

    public InstalledModel activeModel() {
        return runtime.activeModel();
    }

    /** Which attachments the loaded model takes; never null. */
    public MediaSupport mediaSupport() {
        return runtime.mediaSupport();
    }

    /** What the loaded model was made for. */
    public ModelSpecialty specialty() {
        InstalledModel model = runtime.activeModel();
        return model == null ? ModelSpecialty.CONVERSATION : ModelSpecialty.of(model.fileName());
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
        executors.inference().execute(this::applyTemperature);
    }

    public void activateModel(InstalledModel model, Callback<InstalledModel> callback) {
        executors.inference().execute(() -> {
            try {
                runtime.activate(model);
                // A fresh native context starts at the template's own defaults.
                runtime.applyReasoning(
                        runtime.reasoningSupport().resolve(settings.reasoningEffort()));
                applyTemperature();
                executors.postToMain(() -> callback.onSuccess(model));
            } catch (Exception error) {
                executors.postToMain(() -> callback.onError(error));
            }
        });
    }

    /** Copying text from a photo or a recording leaves no room for creativity. */
    private void applyTemperature() {
        runtime.applyTemperature(specialty().isConversational() ? settings.temperature() : 0f);
    }

    /** Drops the primed context so the next turn picks up a changed formatting style. */
    public void invalidateConversation() {
        runtime.invalidateConversation();
    }

    public void shutdown() {
        executors.inference().execute(runtime::release);
    }

    /**
     * Whether the loaded model can take this turn, so that a screen can say so before the
     * message leaves the composer.
     */
    public void requireSupported(UserTurn turn) throws TurnRejectedException {
        generator.requireSupported(turn);
    }

    public Cancellable send(long sessionId, UserTurn turn, StreamCallback callback) {
        CancellationSignal signal = new CancellationSignal();
        executors.inference().execute(() -> stream(sessionId, turn, callback, signal));
        return new Cancellable() {
            @Override
            public void cancel() {
                signal.cancel();
                // Between tokens the signal is enough; a long prompt or a photo needs a push.
                runtime.setInterrupted(true);
            }

            @Override
            public boolean isCancelled() {
                return signal.isCancelled();
            }
        };
    }

    /**
     * The user's turn is stored and shown first, so the bubble appears the moment the task
     * starts rather than after the context has been prepared. History is read before the
     * turn is appended, otherwise the recap would repeat the message that is about to be
     * sent as the prompt.
     */
    private void stream(long sessionId, UserTurn turn, StreamCallback callback,
                        CancellationSignal signal) {
        // Cleared before the signal is looked at, so a cancel can never slip in between.
        runtime.setInterrupted(false);
        try {
            generator.requireSupported(turn);
            List<ChatMessage> priorTurns = repository.messagesOf(sessionId);
            ChatMessage userMessage = repository.appendMessage(
                    sessionId, MessageRole.USER, turn.text(), turn.attachment());
            post(() -> callback.onUserMessageStored(userMessage));

            String answer = signal.isCancelled() ? "" : generator.generate(sessionId, turn, priorTurns,
                    settings.responseStyle(), responseTokens(), relay(callback), signal).trim();
            if (signal.isCancelled()) {
                // The native context holds an unterminated turn; force a re-prime next time.
                runtime.invalidateConversation();
            }
            if (answer.isEmpty()) {
                post(signal.isCancelled() ? callback::onStopped : callback::onEmptyAnswer);
                return;
            }
            ChatMessage reply = repository.appendMessage(
                    sessionId, MessageRole.ASSISTANT, answer, null);
            post(() -> callback.onCompleted(reply));
        } catch (Exception error) {
            runtime.invalidateConversation();
            // An interrupted prompt surfaces as a decoding failure, but it was the user's wish.
            post(signal.isCancelled() ? callback::onStopped : () -> callback.onFailed(error));
        }
    }

    private TurnGenerator.Listener relay(StreamCallback callback) {
        return new TurnGenerator.Listener() {
            @Override
            public void onPreparingContext() {
                post(callback::onPreparingContext);
            }

            @Override
            public void onGenerationStarted() {
                post(callback::onGenerationStarted);
            }

            @Override
            public void onReadingAttachment(Attachment attachment) {
                post(() -> callback.onReadingAttachment(attachment));
            }

            @Override
            public void onPartialResponse(String text) {
                post(() -> callback.onPartialResponse(text));
            }
        };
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
