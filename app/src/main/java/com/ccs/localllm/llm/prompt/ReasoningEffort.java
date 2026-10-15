package com.ccs.localllm.llm.prompt;

/**
 * How much thinking the model is asked to do before it answers.
 *
 * <p>This is not a prompt instruction but a chat-template input: {@link #OFF} switches the
 * template's {@code enable_thinking} variable off, and the graded values are passed as its
 * {@code reasoning_effort} keyword argument. A model whose template reads neither cannot be
 * steered this way — see {@link ReasoningSupport}.
 */
public enum ReasoningEffort {

    /** No thinking at all: the template opens and closes the scratchpad for the model. */
    OFF(""),

    /** Whatever the model's template does on its own. */
    DEFAULT(""),

    MINIMAL("minimal"),
    LOW("low"),
    MEDIUM("medium"),
    HIGH("high"),
    MAX("max");

    private final String templateValue;

    ReasoningEffort(String templateValue) {
        this.templateValue = templateValue;
    }

    public static ReasoningEffort from(String stored) {
        for (ReasoningEffort effort : values()) {
            if (effort.name().equalsIgnoreCase(stored)) {
                return effort;
            }
        }
        return DEFAULT;
    }

    public boolean isThinkingEnabled() {
        return this != OFF;
    }

    /** The {@code reasoning_effort} value, or an empty string to leave the default alone. */
    public String templateValue() {
        return templateValue;
    }
}
