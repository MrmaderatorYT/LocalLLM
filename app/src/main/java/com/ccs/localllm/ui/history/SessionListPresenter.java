package com.ccs.localllm.ui.history;

import com.ccs.localllm.core.Async;
import com.ccs.localllm.core.Callback;
import com.ccs.localllm.data.chat.ChatRepository;
import com.ccs.localllm.model.ChatSession;

import java.util.List;

/**
 * Owns the history drawer: which conversations exist and which one is open.
 *
 * <p>Sessions the user opened but never wrote in are dropped on start, so the list only
 * ever shows real conversations.
 */
public final class SessionListPresenter {

    public interface View {

        void showSessions(List<ChatSession> sessions, long activeSessionId);

        void showHistoryEmpty(boolean empty);

        void openSession(ChatSession session);

        void showError(Throwable error);
    }

    private final ChatRepository repository;
    private final Async async;

    private View view;
    private long activeSessionId = ChatSession.NO_ID;

    public SessionListPresenter(ChatRepository repository, Async async) {
        this.repository = repository;
        this.async = async;
    }

    public void attach(View view) {
        this.view = view;
    }

    public void detach() {
        this.view = null;
    }

    public long activeSessionId() {
        return activeSessionId;
    }

    /** Opens the most recent conversation, creating one when the history is empty. */
    public void bootstrap(String defaultTitle, String modelName) {
        async.load(() -> {
            repository.purgeEmptySessions();
            List<ChatSession> sessions = repository.allSessions();
            if (sessions.isEmpty()) {
                repository.createSession(defaultTitle, modelName);
                sessions = repository.allSessions();
            }
            return sessions;
        }, sessionsCallback(true));
    }

    public void refresh() {
        async.load(repository::allSessions, sessionsCallback(false));
    }

    public void startNewSession(String defaultTitle, String modelName) {
        async.load(() -> {
            repository.purgeEmptySessions();
            return repository.createSession(defaultTitle, modelName);
        }, new Callback<ChatSession>() {
            @Override
            public void onSuccess(ChatSession session) {
                open(session);
                refresh();
            }

            @Override
            public void onError(Throwable error) {
                notifyError(error);
            }
        });
    }

    public void delete(ChatSession session, String defaultTitle, String modelName) {
        boolean wasActive = session.id() == activeSessionId;
        async.load(() -> {
            repository.deleteSession(session.id());
            List<ChatSession> remaining = repository.allSessions();
            if (wasActive && remaining.isEmpty()) {
                repository.createSession(defaultTitle, modelName);
                remaining = repository.allSessions();
            }
            return remaining;
        }, sessionsCallback(wasActive));
    }

    public void setActiveSession(long sessionId) {
        this.activeSessionId = sessionId;
    }

    private Callback<List<ChatSession>> sessionsCallback(boolean openFirst) {
        return new Callback<List<ChatSession>>() {
            @Override
            public void onSuccess(List<ChatSession> sessions) {
                if (openFirst && !sessions.isEmpty()) {
                    open(sessions.get(0));
                }
                if (view != null) {
                    view.showSessions(sessions, activeSessionId);
                    view.showHistoryEmpty(sessions.isEmpty());
                }
            }

            @Override
            public void onError(Throwable error) {
                notifyError(error);
            }
        };
    }

    private void open(ChatSession session) {
        activeSessionId = session.id();
        if (view != null) {
            view.openSession(session);
        }
    }

    private void notifyError(Throwable error) {
        if (view != null) {
            view.showError(error);
        }
    }
}
