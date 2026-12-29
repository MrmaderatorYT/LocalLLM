package com.ccs.localllm.ui.chat;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.ccs.localllm.databinding.ItemMessageAssistantBinding;
import com.ccs.localllm.databinding.ItemMessageUserBinding;
import com.ccs.localllm.model.Attachment;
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

        /** Read the answer aloud, or stop when it is the one being read. */
        void onSpeakRequested(ChatMessage message);

        void onPlayRequested(Attachment recording);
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
    private static final Object PAYLOAD_SPEAKING = new Object();

    private final List<ChatMessage> messages = new ArrayList<>();
    private final Set<Long> flippedReasoning = new HashSet<>();
    private final RichTextRenderer renderer;
    private final ThumbnailLoader thumbnails;
    private final ActionListener listener;

    private boolean streaming;
    private long speakingId = ChatMessage.NO_ID;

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

    MessageAdapter(RichTextRenderer renderer, ThumbnailLoader thumbnails, ActionListener listener) {
        this.renderer = renderer;
        this.thumbnails = thumbnails;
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

    /** Safe to repeat: a turn may announce its start again after rebuilding the context. */
    public void startStreaming(long sessionId) {
        if (streaming) {
            return;
        }
        streaming = true;
        // The placeholder shares NO_ID with every earlier one, so its toggle state is dropped.
        flippedReasoning.remove(ChatMessage.NO_ID);
        append(new ChatMessage(ChatMessage.NO_ID, sessionId, MessageRole.ASSISTANT, "", null,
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

    public long speakingId() {
        return speakingId;
    }

    /** @param messageId the answer being read aloud, or {@link ChatMessage#NO_ID}. */
    public void setSpeaking(long messageId) {
        long previous = speakingId;
        speakingId = messageId;
        for (int position = 0; position < messages.size(); position++) {
            long id = messages.get(position).id();
            if (id != ChatMessage.NO_ID && (id == previous || id == messageId)) {
                notifyItemChanged(position, PAYLOAD_SPEAKING);
            }
        }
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
            return new UserMessageViewHolder(ItemMessageUserBinding.inflate(inflater, parent, false),
                    thumbnails, listener);
        }
        return new AssistantMessageViewHolder(
                ItemMessageAssistantBinding.inflate(inflater, parent, false), renderer, listener,
                reasoningState);
    }

    @Override
    public void onBindViewHolder(@NonNull MessageViewHolder holder, int position) {
        holder.bind(messages.get(position), isStreamingPosition(position));
        bindSpeaking(holder, position);
    }

    private void bindSpeaking(MessageViewHolder holder, int position) {
        if (holder instanceof AssistantMessageViewHolder) {
            ((AssistantMessageViewHolder) holder).showSpeaking(
                    speakingId != ChatMessage.NO_ID && messages.get(position).id() == speakingId);
        }
    }

    @Override
    public void onBindViewHolder(@NonNull MessageViewHolder holder, int position,
                                 @NonNull List<Object> payloads) {
        if (payloads.contains(PAYLOAD_SPEAKING)) {
            bindSpeaking(holder, position);
            if (payloads.size() == 1) {
                return;
            }
        }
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
