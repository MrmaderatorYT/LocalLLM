package com.ccs.localllm.model;

import com.ccs.localllm.core.Texts;

/** What the user is looking for in the catalogue. */
public final class ModelQuery {

    private final String text;
    private final boolean uncensoredOnly;
    private final MediaFilter media;

    public ModelQuery(String text, boolean uncensoredOnly, MediaFilter media) {
        this.text = Texts.orEmpty(text).trim();
        this.uncensoredOnly = uncensoredOnly;
        this.media = media;
    }

    public String text() {
        return text;
    }

    /** Restricts results to models published without refusal training. */
    public boolean uncensoredOnly() {
        return uncensoredOnly;
    }

    public MediaFilter media() {
        return media;
    }

    public boolean hasText() {
        return !text.isEmpty();
    }
}
