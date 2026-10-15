package com.ccs.localllm.ui.history;

import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.localllm.R;
import com.ccs.localllm.databinding.ItemChatSessionBinding;
import com.ccs.localllm.model.ChatSession;

import java.util.ArrayList;
import java.util.List;

/** Conversations shown in the history drawer, newest first. */
public final class SessionAdapter extends RecyclerView.Adapter<SessionAdapter.SessionViewHolder> {

    public interface Listener {

        void onSessionSelected(ChatSession session);

        void onSessionDeleteRequested(ChatSession session);
    }

    private final List<ChatSession> sessions = new ArrayList<>();
    private final Listener listener;

    private long activeSessionId = ChatSession.NO_ID;

    public SessionAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<ChatSession> items, long activeSessionId) {
        this.activeSessionId = activeSessionId;
        sessions.clear();
        sessions.addAll(items);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public SessionViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new SessionViewHolder(ItemChatSessionBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull SessionViewHolder holder, int position) {
        holder.bind(sessions.get(position), activeSessionId, listener);
    }

    @Override
    public int getItemCount() {
        return sessions.size();
    }

    static final class SessionViewHolder extends RecyclerView.ViewHolder {

        private final ItemChatSessionBinding binding;

        SessionViewHolder(ItemChatSessionBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }

        void bind(ChatSession session, long activeSessionId, Listener listener) {
            binding.textSessionTitle.setText(session.title());
            binding.textSessionMeta.setText(binding.getRoot().getContext().getString(
                    R.string.history_session_meta, relativeTime(session), session.messageCount()));
            binding.sessionRow.setActivated(session.id() == activeSessionId);
            binding.sessionRow.setOnClickListener(view -> listener.onSessionSelected(session));
            binding.buttonDeleteSession.setOnClickListener(
                    view -> listener.onSessionDeleteRequested(session));
        }

        private CharSequence relativeTime(ChatSession session) {
            return DateUtils.getRelativeTimeSpanString(session.updatedAt(),
                    System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS);
        }
    }
}
