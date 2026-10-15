package com.ccs.localllm.model;

/**
 * Splits a raw assistant reply into the reasoning trace and the answer proper.
 *
 * <p>Reasoning models wrap their scratchpad in a tag pair — {@code <think>…</think>} for the
 * Qwen and DeepSeek families, {@code <thinking>} or {@code <reasoning>} elsewhere. The stored
 * message keeps the reply exactly as the model produced it, so the split happens at render
 * time and old conversations gain the reasoning view without a migration.
 *
 * <p>The trace has to be pulled out rather than left in place: Markdown treats an unknown tag
 * as raw HTML, and an unclosed one swallows everything after it — a reply whose token budget
 * ran out mid-thought used to render as an empty bubble.
 */
public final class AssistantAnswer {

    private static final String[][] TAGS = {
            {"<think>", "</think>"},
            {"<thinking>", "</thinking>"},
            {"<reasoning>", "</reasoning>"},
    };

    private final String reasoning;
    private final String answer;
    private final boolean truncated;

    private AssistantAnswer(String reasoning, String answer, boolean truncated) {
        this.reasoning = reasoning;
        this.answer = answer;
        this.truncated = truncated;
    }

    public static AssistantAnswer of(String content) {
        String raw = content == null ? "" : content;
        for (String[] tag : TAGS) {
            int open = indexOfIgnoreCase(raw, tag[0]);
            if (open < 0) {
                continue;
            }
            int reasoningStart = open + tag[0].length();
            int close = indexOfIgnoreCase(raw, tag[1], reasoningStart);
            if (close < 0) {
                // Still thinking, or the budget ran out before the closing tag.
                return new AssistantAnswer(raw.substring(reasoningStart).trim(),
                        raw.substring(0, open).trim(), true);
            }
            String tail = raw.substring(close + tag[1].length());
            return new AssistantAnswer(raw.substring(reasoningStart, close).trim(),
                    (raw.substring(0, open) + tail).trim(), false);
        }
        return new AssistantAnswer("", raw.trim(), false);
    }

    /** The scratchpad without its tags, or an empty string for a model that does not think. */
    public String reasoning() {
        return reasoning;
    }

    /** The reply with the scratchpad removed. Empty while the model is still thinking. */
    public String answer() {
        return answer;
    }

    public boolean hasReasoning() {
        return !reasoning.isEmpty();
    }

    public boolean hasAnswer() {
        return !answer.isEmpty();
    }

    /** True while the reasoning tag is still open: the answer is yet to come, or never came. */
    public boolean isTruncated() {
        return truncated;
    }

    private static int indexOfIgnoreCase(String haystack, String needle) {
        return indexOfIgnoreCase(haystack, needle, 0);
    }

    private static int indexOfIgnoreCase(String haystack, String needle, int from) {
        return haystack.toLowerCase().indexOf(needle, from);
    }
}
