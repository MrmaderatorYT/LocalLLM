package com.ccs.localllm.ui.chat;

import android.view.View;

import com.ccs.localllm.R;
import com.ccs.localllm.databinding.ItemMessageAssistantBinding;
import com.ccs.localllm.model.AssistantAnswer;
import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.ui.text.RichTextRenderer;

/**
 * Left-aligned bubble that renders the Notion-style answer, with the model's reasoning
 * trace in a collapsible section above it.
 *
 * <p>While tokens stream in the text stays raw: re-parsing Markdown and LaTeX on every
 * token would stall the UI thread. The rich document is built once the answer is complete.
 *
 * <p>The trace is expanded by default only while it is the sole thing the model has produced —
 * that is, while it is still thinking, or when the token budget ran out before an answer
 * appeared. A finished answer starts collapsed and the header toggles it.
 */
final class AssistantMessageViewHolder extends MessageViewHolder {

    private static final float CHEVRON_COLLAPSED = 0f;
    private static final float CHEVRON_EXPANDED = 90f;

    private final ItemMessageAssistantBinding binding;
    private final RichTextRenderer renderer;
    private final MessageAdapter.ActionListener listener;
    private final MessageAdapter.ReasoningState reasoningState;

    AssistantMessageViewHolder(ItemMessageAssistantBinding binding, RichTextRenderer renderer,
                               MessageAdapter.ActionListener listener,
                               MessageAdapter.ReasoningState reasoningState) {
        super(binding.getRoot());
        this.binding = binding;
        this.renderer = renderer;
        this.listener = listener;
        this.reasoningState = reasoningState;
    }

    @Override
    void bind(ChatMessage message, boolean streaming) {
        renderText(message, streaming);
        binding.buttonCopy.setVisibility(streaming ? View.GONE : View.VISIBLE);
        binding.buttonSpeak.setVisibility(streaming ? View.GONE : View.VISIBLE);
        binding.buttonSpeak.setOnClickListener(view -> listener.onSpeakRequested(message));
        binding.buttonCopy.setOnClickListener(view -> listener.onCopyRequested(message));
        binding.reasoningHeader.setOnClickListener(
                view -> reasoningState.toggle(getBindingAdapterPosition(), message.id()));
    }

    void showSpeaking(boolean speaking) {
        binding.buttonSpeak.setImageResource(speaking ? R.drawable.ic_stop : R.drawable.ic_volume_up);
        binding.buttonSpeak.setContentDescription(binding.getRoot().getContext().getString(
                speaking ? R.string.cd_stop_reading : R.string.cd_read_aloud));
    }

    @Override
    void renderText(ChatMessage message, boolean streaming) {
        AssistantAnswer parsed = AssistantAnswer.of(message.content());
        showReasoning(message, parsed, streaming);
        showAnswer(parsed, streaming);
    }

    private void showReasoning(ChatMessage message, AssistantAnswer parsed, boolean streaming) {
        if (!parsed.hasReasoning()) {
            binding.reasoningBlock.setVisibility(View.GONE);
            return;
        }
        boolean expandedByDefault = streaming || !parsed.hasAnswer();
        boolean expanded = reasoningState.isExpanded(message.id(), expandedByDefault);

        binding.reasoningBlock.setVisibility(View.VISIBLE);
        binding.textReasoningLabel.setText(
                streaming && !parsed.hasAnswer() ? R.string.chat_reasoning_active
                        : R.string.chat_reasoning);
        binding.iconReasoningToggle.setRotation(expanded ? CHEVRON_EXPANDED : CHEVRON_COLLAPSED);
        binding.textReasoning.setVisibility(expanded ? View.VISIBLE : View.GONE);
        if (expanded) {
            binding.textReasoning.setText(parsed.reasoning());
        }
    }

    /**
     * A reply that never left the scratchpad would leave an empty bubble, so it says why
     * instead of showing nothing.
     */
    private void showAnswer(AssistantAnswer parsed, boolean streaming) {
        if (parsed.hasAnswer()) {
            binding.cardAnswer.setVisibility(View.VISIBLE);
            if (streaming) {
                renderer.renderPlain(binding.textMessage, parsed.answer());
            } else {
                renderer.render(binding.textMessage, parsed.answer());
            }
            return;
        }
        if (streaming || !parsed.isTruncated()) {
            binding.cardAnswer.setVisibility(View.GONE);
            return;
        }
        binding.cardAnswer.setVisibility(View.VISIBLE);
        binding.textMessage.setText(R.string.chat_answer_truncated);
    }
}
