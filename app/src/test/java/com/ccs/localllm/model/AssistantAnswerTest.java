package com.ccs.localllm.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Guards the case that made a reply look empty: Qwen3 spent the whole token budget inside an
 * unclosed {@code <think>} block, and the Markdown renderer hid it as raw HTML.
 */
public class AssistantAnswerTest {

    @Test
    public void separatesReasoningFromAnswer() {
        AssistantAnswer parsed = AssistantAnswer.of("<think>The user greets me.</think>\n\nПривіт!");

        assertEquals("The user greets me.", parsed.reasoning());
        assertEquals("Привіт!", parsed.answer());
        assertFalse(parsed.isTruncated());
    }

    @Test
    public void keepsUnclosedReasoningAsTrace() {
        AssistantAnswer parsed = AssistantAnswer.of("<think>Okay, the user just said \"Hi\"");

        assertTrue(parsed.hasReasoning());
        assertFalse(parsed.hasAnswer());
        assertTrue(parsed.isTruncated());
    }

    @Test
    public void acceptsThinkingAndReasoningTags() {
        assertEquals("plan", AssistantAnswer.of("<thinking>plan</thinking>done").reasoning());
        assertEquals("done", AssistantAnswer.of("<reasoning>plan</reasoning>done").answer());
    }

    @Test
    public void leavesOrdinaryRepliesUntouched() {
        AssistantAnswer parsed = AssistantAnswer.of("## Заголовок\n\nТекст відповіді");

        assertFalse(parsed.hasReasoning());
        assertEquals("## Заголовок\n\nТекст відповіді", parsed.answer());
    }

    @Test
    public void keepsTextThatPrecedesTheTrace() {
        AssistantAnswer parsed = AssistantAnswer.of("Коротко: <think>details</think> так.");

        assertEquals("details", parsed.reasoning());
        assertEquals("Коротко:  так.", parsed.answer());
    }
}
