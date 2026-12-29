package com.ccs.localllm.ui.chat;

import android.view.View;

import com.ccs.localllm.data.media.WavFile;
import com.ccs.localllm.databinding.ItemMessageUserBinding;
import com.ccs.localllm.model.Attachment;
import com.ccs.localllm.model.ChatMessage;

/** Right-aligned bubble; the user's own text is never re-formatted. */
final class UserMessageViewHolder extends MessageViewHolder {

    private final ItemMessageUserBinding binding;
    private final ThumbnailLoader thumbnails;
    private final MessageAdapter.ActionListener listener;

    UserMessageViewHolder(ItemMessageUserBinding binding, ThumbnailLoader thumbnails,
                          MessageAdapter.ActionListener listener) {
        super(binding.getRoot());
        this.binding = binding;
        this.thumbnails = thumbnails;
        this.listener = listener;
    }

    @Override
    void bind(ChatMessage message, boolean streaming) {
        renderText(message, streaming);
        Attachment attachment = message.attachment();
        boolean photo = attachment != null && attachment.isImage();
        boolean recording = attachment != null && attachment.isAudio();
        binding.imagePhoto.setVisibility(photo ? View.VISIBLE : View.GONE);
        binding.buttonRecording.setVisibility(recording ? View.VISIBLE : View.GONE);
        if (photo) {
            thumbnails.load(binding.imagePhoto, attachment);
        }
        if (recording) {
            binding.buttonRecording.setText(
                    Durations.format(WavFile.durationMillis(attachment.file())));
            binding.buttonRecording.setOnClickListener(
                    view -> listener.onPlayRequested(attachment));
        }
    }

    @Override
    void renderText(ChatMessage message, boolean streaming) {
        binding.textMessage.setText(message.content());
        binding.textMessage.setVisibility(message.content().isEmpty() ? View.GONE : View.VISIBLE);
    }
}
