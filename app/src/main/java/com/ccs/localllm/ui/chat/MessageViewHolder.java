package com.ccs.localllm.ui.chat;

import android.view.View;

import androidx.recyclerview.widget.RecyclerView;

import com.ccs.localllm.model.ChatMessage;

/** Common contract of the user and assistant bubbles. */
abstract class MessageViewHolder extends RecyclerView.ViewHolder {

    MessageViewHolder(View itemView) {
        super(itemView);
    }

    /** Full bind, including click listeners. */
    abstract void bind(ChatMessage message, boolean streaming);

    /** Cheap update used while tokens keep arriving. */
    abstract void renderText(ChatMessage message, boolean streaming);
}
