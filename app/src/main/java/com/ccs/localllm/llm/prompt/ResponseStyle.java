package com.ccs.localllm.llm.prompt;

/** How the assistant is asked to format its answers. */
public enum ResponseStyle {

    /** Notion-like rich document: Markdown structure plus LaTeX mathematics. */
    NOTION_RICH,

    /** Unformatted prose, for weak models that stumble over Markdown. */
    PLAIN;

    public static ResponseStyle from(String stored) {
        for (ResponseStyle style : values()) {
            if (style.name().equalsIgnoreCase(stored)) {
                return style;
            }
        }
        return NOTION_RICH;
    }

    public boolean isRich() {
        return this == NOTION_RICH;
    }

    public ResponseStyle toggled() {
        return isRich() ? PLAIN : NOTION_RICH;
    }
}
