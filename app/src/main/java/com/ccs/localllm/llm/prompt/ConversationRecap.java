package com.ccs.localllm.llm.prompt;

import com.ccs.localllm.core.Texts;
import com.ccs.localllm.model.AssistantAnswer;
import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.model.MessageRole;

import java.util.List;

/**
 * Condenses earlier turns into a plain-text recap.
 *
 * <p>The native runtime keeps a conversation only in its KV cache, which is lost when
 * the process dies or another model is loaded. Re-opening an old chat therefore replays
 * the transcript inside the system prompt, newest turns first in priority, within a
 * fixed character budget.
 */
public final class ConversationRecap {

    private static final int MAX_CHARS = 2400;
    private static final int MAX_MESSAGE_CHARS = 600;
    private static final String USER_LABEL = "User: ";
    private static final String ASSISTANT_LABEL = "Assistant: ";

    public String build(List<ChatMessage> history) {
        if (history == null || history.isEmpty()) {
            return "";
        }
        StringBuilder recap = new StringBuilder();
        int budget = MAX_CHARS;
        for (int i = history.size() - 1; i >= 0 && budget > 0; i--) {
            String line = format(history.get(i));
            if (line.isEmpty()) {
                continue;
            }
            if (line.length() > budget) {
                break;
            }
            recap.insert(0, line);
            budget -= line.length();
        }
        return recap.toString().trim();
    }

    /** The file itself is not replayed; the answer that followed says what was in it. */
    private static String attachmentNote(ChatMessage message) {
        if (message.attachment() == null) {
            return "";
        }
        return message.attachment().isImage() ? "[sent a photo] " : "[sent a recording] ";
    }

    /**
     * The reasoning trace is left out: it is several times longer than the answer it led to
     * and replaying it would spend the recap's budget on a scratchpad the model has no use for.
     */
    private String format(ChatMessage message) {
        boolean fromUser = message.role() == MessageRole.USER;
        String text = fromUser ? attachmentNote(message) + message.content()
                : AssistantAnswer.of(message.content()).answer();
        if (Texts.isBlank(text)) {
            return "";
        }
        String label = fromUser ? USER_LABEL : ASSISTANT_LABEL;
        return label + Texts.ellipsize(Texts.singleLine(text), MAX_MESSAGE_CHARS) + "\n";
    }
}
