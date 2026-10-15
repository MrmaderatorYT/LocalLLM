package com.ccs.localllm.ui.history;

import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.OnBackPressedDispatcher;
import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.lifecycle.LifecycleOwner;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.ccs.localllm.R;
import com.ccs.localllm.databinding.ViewHistoryDrawerBinding;
import com.ccs.localllm.model.ChatSession;

import java.util.List;

/**
 * Everything about the history drawer in one place: the list of conversations, the
 * "new chat" action, opening and deleting, and closing the drawer on back.
 *
 * <p>The hosting screen only learns which conversation to display.
 */
public final class HistoryDrawerController
        implements SessionListPresenter.View, SessionAdapter.Listener {

    /** Implemented by the screen that shows the drawer. */
    public interface Host {

        void onSessionOpened(long sessionId);

        /** Title given to a conversation until its first message replaces it. */
        String newChatTitle();

        String activeModelName();

        void showNotice(@StringRes int messageRes);

        void showFailure(Throwable error);
    }

    private final DrawerLayout drawerLayout;
    private final ViewHistoryDrawerBinding binding;
    private final SessionListPresenter presenter;
    private final SessionAdapter adapter;
    private final Host host;

    public HistoryDrawerController(DrawerLayout drawerLayout, ViewHistoryDrawerBinding binding,
                                   SessionListPresenter presenter, Host host) {
        this.drawerLayout = drawerLayout;
        this.binding = binding;
        this.presenter = presenter;
        this.host = host;
        this.adapter = new SessionAdapter(this);

        binding.recyclerSessions.setLayoutManager(new LinearLayoutManager(drawerLayout.getContext()));
        binding.recyclerSessions.setAdapter(adapter);
        binding.buttonNewChat.setOnClickListener(view -> startNewChat());
        presenter.attach(this);
    }

    /** Opens the most recent conversation, or creates the very first one. */
    public void bootstrap() {
        presenter.bootstrap(host.newChatTitle(), host.activeModelName());
    }

    /** Picks up a renamed title or a new message count. */
    public void refresh() {
        presenter.refresh();
    }

    public void open() {
        drawerLayout.openDrawer(GravityCompat.START);
    }

    public void startNewChat() {
        close();
        presenter.startNewSession(host.newChatTitle(), host.activeModelName());
    }

    /** Makes the back gesture close the drawer before it leaves the screen. */
    public void handleBackWith(OnBackPressedDispatcher dispatcher, LifecycleOwner owner) {
        OnBackPressedCallback callback = new OnBackPressedCallback(false) {
            @Override
            public void handleOnBackPressed() {
                close();
            }
        };
        dispatcher.addCallback(owner, callback);
        drawerLayout.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerOpened(@NonNull View drawerView) {
                callback.setEnabled(true);
            }

            @Override
            public void onDrawerClosed(@NonNull View drawerView) {
                callback.setEnabled(false);
            }
        });
    }

    public void detach() {
        presenter.detach();
    }

    @Override
    public void showSessions(List<ChatSession> sessions, long activeSessionId) {
        adapter.submit(sessions, activeSessionId);
    }

    @Override
    public void showHistoryEmpty(boolean empty) {
        binding.textHistoryEmpty.setVisibility(empty ? View.VISIBLE : View.GONE);
    }

    @Override
    public void openSession(ChatSession session) {
        host.onSessionOpened(session.id());
    }

    @Override
    public void showError(Throwable error) {
        host.showFailure(error);
    }

    @Override
    public void onSessionSelected(ChatSession session) {
        close();
        presenter.setActiveSession(session.id());
        presenter.refresh();
        host.onSessionOpened(session.id());
    }

    @Override
    public void onSessionDeleteRequested(ChatSession session) {
        presenter.delete(session, host.newChatTitle(), host.activeModelName());
        host.showNotice(R.string.history_deleted);
    }

    private void close() {
        drawerLayout.closeDrawer(GravityCompat.START);
    }
}
