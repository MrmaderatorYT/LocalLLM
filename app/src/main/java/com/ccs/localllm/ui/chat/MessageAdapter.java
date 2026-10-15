package com.ccs.localllm.ui.chat;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.localllm.databinding.ItemMessageAssistantBinding;
import com.ccs.localllm.databinding.ItemMessageUserBinding;
import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.model.MessageRole;
import com.ccs.localllm.ui.text.RichTextRenderer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Owns the visible transcript, including the answer that is still being generated:
 * the placeholder bubble is appended when generation starts, refreshed on every token
 * and replaced by the persisted message at the end.
 */
public final class MessageAdapter extends RecyclerView.Adapter<MessageViewHolder> {

    public interface ActionListener {
        void onCopyRequested(ChatMessage message);
    }

    /**
     * Which reasoning traces the user opened or closed by hand. Only the deviations from the
     * default are kept, so a bubble that has not been touched follows the default as its
     * content changes — expanded while the model thinks, collapsed once an answer arrives.
     */
    interface ReasoningState {

        boolean isExpanded(long messageId, boolean expandedByDefault);

        void toggle(int position, long messageId);
    }

    private static final int TYPE_USER = 0;
    private static final int TYPE_ASSISTANT = 1;
    private static final Object PAYLOAD_TEXT = new Object();

    private final List<ChatMessage> messages = new ArrayList<>();
    private final Set<Long> flippedReasoning = new HashSet<>();
    private final RichTextRenderer renderer;
    private final ActionListener listener;

    private boolean streaming;

    private final ReasoningState reasoningState = new ReasoningState() {

        @Override
        public boolean isExpanded(long messageId, boolean expandedByDefault) {
            return expandedByDefault != flippedReasoning.contains(messageId);
        }

        @Override
        public void toggle(int position, long messageId) {
            if (!flippedReasoning.remove(messageId)) {
                flippedReasoning.add(messageId);
            }
            if (position != RecyclerView.NO_POSITION) {
                notifyItemChanged(position, PAYLOAD_TEXT);
            }
        }
    };

    public MessageAdapter(RichTextRenderer renderer, ActionListener listener) {
        this.renderer = renderer;
        this.listener = listener;
        setHasStableIds(false);
    }

    public void submit(List<ChatMessage> items) {
        streaming = false;
        flippedReasoning.clear();
        messages.clear();
        messages.addAll(items);
        notifyDataSetChanged();
    }

    public void append(ChatMessage message) {
        messages.add(message);
        notifyItemInserted(messages.size() - 1);
    }

    public void startStreaming(long sessionId) {
        streaming = true;
        // The placeholder shares NO_ID with every earlier one, so its toggle state is dropped.
        flippedReasoning.remove(ChatMessage.NO_ID);
        append(new ChatMessage(ChatMessage.NO_ID, sessionId, MessageRole.ASSISTANT, "",
                System.currentTimeMillis()));
    }

    public void updateStreamingText(String text) {
        if (!streaming || messages.isEmpty()) {
            return;
        }
        int position = lastPosition();
        messages.set(position, messages.get(position).withContent(text));
        notifyItemChanged(position, PAYLOAD_TEXT);
    }

    /** Swaps the placeholder for the persisted message and renders it as rich text. */
    public void finishStreaming(ChatMessage stored) {
        if (!streaming || messages.isEmpty()) {
            append(stored);
            return;
        }
        streaming = false;
        int position = lastPosition();
        messages.set(position, stored);
        notifyItemChanged(position);
    }

    public void discardStreaming() {
        if (!streaming || messages.isEmpty()) {
            return;
        }
        streaming = false;
        int position = lastPosition();
        messages.remove(position);
        notifyItemRemoved(position);
    }

    public boolean isEmpty() {
        return messages.isEmpty();
    }

    public int lastPosition() {
        return messages.size() - 1;
    }

    @Override
    public int getItemViewType(int position) {
        return messages.get(position).role() == MessageRole.USER ? TYPE_USER : TYPE_ASSISTANT;
    }

    @NonNull
    @Override
    public MessageViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        LayoutInflater inflater = LayoutInflater.from(parent.getContext());
        if (viewType == TYPE_USER) {
            return new UserMessageViewHolder(ItemMessageUserBinding.inflate(inflater, parent, false));
        }
        return new AssistantMessageViewHolder(
                ItemMessageAssistantBinding.inflate(inflater, parent, false), renderer, listener,
                reasoningState);
    }

    @Override
    public void onBindViewHolder(@NonNull MessageViewHolder holder, int position) {
        holder.bind(messages.get(position), isStreamingPosition(position));
    }

    @Override
    public void onBindViewHolder(@NonNull MessageViewHolder holder, int position,
                                 @NonNull List<Object> payloads) {
        if (payloads.contains(PAYLOAD_TEXT)) {
            holder.renderText(messages.get(position), isStreamingPosition(position));
            return;
        }
        super.onBindViewHolder(holder, position, payloads);
    }

    @Override
    public int getItemCount() {
        return messages.size();
    }

    private boolean isStreamingPosition(int position) {
        return streaming && position == lastPosition();
    }
}
