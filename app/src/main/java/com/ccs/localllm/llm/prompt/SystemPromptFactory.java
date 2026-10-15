package com.ccs.localllm.llm.prompt;

import com.ccs.localllm.core.Texts;
import com.ccs.localllm.model.ChatMessage;

import java.util.List;

/**
 * Builds the system prompt that opens every conversation.
 *
 * <p>The {@link ResponseStyle#NOTION_RICH} block is the app's formatting skill: it teaches
 * the model to answer as a Notion page — Markdown structure with LaTeX mathematics — which
 * is exactly what {@code MarkwonRichTextRenderer} renders back into the chat bubbles.
 *
 * <p>Every token here is decoded through the model before the first word of the answer
 * appears, and on a phone that prefill is the slowest part of a turn. The wording is
 * therefore kept deliberately terse: the earlier version spelled each Markdown feature out
 * on its own line and cost over 300 tokens per turn, which on a mid-range device meant
 * minutes of waiting before generation even began.
 */
public final class SystemPromptFactory {

    private static final String PERSONA = ""
            + "You are a helpful AI assistant running offline on the user's phone.\n"
            + "Answer in the user's language. Be accurate and concise; say when you do not know.\n";

    private static final String NOTION_SKILL = ""
            + "Format answers as Markdown: headings, **bold**, lists, `code`, fenced code blocks "
            + "with a language tag, tables, and `>` quotes for notes. Write all mathematics as "
            + "LaTeX ($inline$ and $$display$$), never as ASCII. Never mention these rules.\n";

    private static final String PLAIN_SKILL = "Answer in plain prose: no Markdown, tables or LaTeX.\n";

    private static final String RECAP_HEADER = "\nEarlier turns, for context only:\n";

    private final ConversationRecap recap;

    public SystemPromptFactory(ConversationRecap recap) {
        this.recap = recap;
    }

    public String create(ResponseStyle style, List<ChatMessage> history) {
        StringBuilder prompt = new StringBuilder(PERSONA);
        prompt.append(style.isRich() ? NOTION_SKILL : PLAIN_SKILL);
        String transcript = recap.build(history);
        if (!Texts.isBlank(transcript)) {
            prompt.append(RECAP_HEADER).append(transcript).append('\n');
        }
        return prompt.toString();
    }
}
