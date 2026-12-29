package com.ccs.localllm.ui.chat;

import com.ccs.localllm.core.Async;
import com.ccs.localllm.core.Callback;
import com.ccs.localllm.core.Cancellable;
import com.ccs.localllm.data.chat.ChatRepository;
import com.ccs.localllm.llm.ConversationService;
import com.ccs.localllm.llm.TurnRejectedException;
import com.ccs.localllm.model.Attachment;
import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.model.ChatSession;
import com.ccs.localllm.model.UserTurn;

import java.util.List;

/**
 * Drives the transcript of one conversation: loading it, sending a turn and streaming
 * the answer back. Knows nothing about models, history or navigation.
 */
public final class ChatPresenter {

    public interface View {

        void showMessages(List<ChatMessage> messages);

        void showUserMessage(ChatMessage message);

        /** The turn was queued; the runtime has not necessarily started on it yet. */
        void showWorkAccepted();

        /** A turn is already in flight and the new one was not accepted. */
        void showBusy();

        /** Feeding the system prompt and history through the model. */
        void showPreparingContext();

        void showGenerationStarted();

        /** A photo is being looked at, or a recording listened to. */
        void showReadingAttachment(Attachment attachment);

        void showPartialAnswer(String text);

        void showAnswer(ChatMessage message);

        void showGenerationStopped();

        /** @param spoken the message was a recording without any words of the user. */
        void showNoAnswer(boolean spoken);

        void showError(Throwable error);

        /** The loaded model cannot take this kind of message, so it was not sent. */
        void showRejection(TurnRejectedException reason);
    }

    private final ChatRepository repository;
    private final ConversationService conversation;
    private final Async async;

    private View view;
    private long sessionId = ChatSession.NO_ID;
    private Cancellable generation = Cancellable.NONE;
    private boolean generating;

    public ChatPresenter(ChatRepository repository, ConversationService conversation, Async async) {
        this.repository = repository;
        this.conversation = conversation;
        this.async = async;
    }

    public void attach(View view) {
        this.view = view;
    }

    /** The running generation deliberately survives: its answer is still persisted. */
    public void detach() {
        this.view = null;
    }

    public long sessionId() {
        return sessionId;
    }

    public boolean isGenerating() {
        return generating;
    }

    public void openSession(long sessionId) {
        this.sessionId = sessionId;
        async.load(() -> repository.messagesOf(sessionId), new Callback<List<ChatMessage>>() {
            @Override
            public void onSuccess(List<ChatMessage> messages) {
                if (view != null) {
                    view.showMessages(messages);
                }
            }

            @Override
            public void onError(Throwable error) {
                if (view != null) {
                    view.showError(error);
                }
            }
        });
    }

    /**
     * @return false when the message was not accepted, so the caller can keep it in the
     * composer instead of silently dropping it.
     */
    public boolean send(UserTurn turn) {
        if (sessionId == ChatSession.NO_ID || turn.isEmpty()) {
            return false;
        }
        if (generating) {
            if (view != null) {
                view.showBusy();
            }
            return false;
        }
        try {
            conversation.requireSupported(turn);
        } catch (TurnRejectedException unsupported) {
            if (view != null) {
                view.showRejection(unsupported);
            }
            return false;
        }
        generating = true;
        // The inference executor is serial and may still be finishing earlier work, so the
        // busy state is shown here rather than when the task eventually starts running.
        if (view != null) {
            view.showWorkAccepted();
        }
        generation = conversation.send(sessionId, turn, new StreamHandler(turn));
        return true;
    }

    public void stopGeneration() {
        generation.cancel();
    }

    private final class StreamHandler implements ConversationService.StreamCallback {

        private final UserTurn turn;

        StreamHandler(UserTurn turn) {
            this.turn = turn;
        }

        @Override
        public void onUserMessageStored(ChatMessage message) {
            if (view != null) {
                view.showUserMessage(message);
            }
        }

        @Override
        public void onPreparingContext() {
            if (view != null) {
                view.showPreparingContext();
            }
        }

        @Override
        public void onGenerationStarted() {
            if (view != null) {
                view.showGenerationStarted();
            }
        }

        @Override
        public void onReadingAttachment(Attachment attachment) {
            if (view != null) {
                view.showReadingAttachment(attachment);
            }
        }

        @Override
        public void onPartialResponse(String text) {
            if (view != null) {
                view.showPartialAnswer(text);
            }
        }

        @Override
        public void onCompleted(ChatMessage message) {
            generating = false;
            if (view != null) {
                view.showAnswer(message);
            }
        }

        @Override
        public void onStopped() {
            generating = false;
            if (view != null) {
                view.showGenerationStopped();
            }
        }

        @Override
        public void onEmptyAnswer() {
            generating = false;
            if (view != null) {
                view.showNoAnswer(turn.hasAttachment() && turn.attachment().isAudio()
                        && turn.text().isEmpty());
            }
        }

        @Override
        public void onFailed(Throwable error) {
            generating = false;
            if (view != null) {
                view.showError(error);
            }
        }
    }
}
