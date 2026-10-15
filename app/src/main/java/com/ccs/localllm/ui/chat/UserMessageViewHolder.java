package com.ccs.localllm.ui.chat;

import com.ccs.localllm.databinding.ItemMessageUserBinding;
import com.ccs.localllm.model.ChatMessage;

/** Right-aligned bubble; the user's own text is never re-formatted. */
final class UserMessageViewHolder extends MessageViewHolder {

    private final ItemMessageUserBinding binding;

    UserMessageViewHolder(ItemMessageUserBinding binding) {
        super(binding.getRoot());
        this.binding = binding;
    }

    @Override
    void bind(ChatMessage message, boolean streaming) {
        renderText(message, streaming);
    }

    @Override
    void renderText(ChatMessage message, boolean streaming) {
        binding.textMessage.setText(message.content());
    }
}
