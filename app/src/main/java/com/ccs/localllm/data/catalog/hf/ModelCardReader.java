package com.ccs.localllm.data.catalog.hf;

import com.ccs.localllm.core.Texts;

/**
 * Turns a raw {@code README.md} model card into a short Markdown description:
 * drops the YAML front matter, HTML noise and badge images that dominate most cards.
 */
final class ModelCardReader {

    private static final int MAX_LENGTH = 1200;
    private static final String FRONT_MATTER_FENCE = "---";
    private static final String HTML_TAGS = "<[^>]*>";
    private static final String HTML_COMMENTS = "(?s)<!--.*?-->";
    private static final String IMAGES = "!\\[[^\\]]*\\]\\([^)]*\\)";
    private static final String BLANK_LINE_RUNS = "\n{3,}";

    String toDescription(String rawCard) {
        if (Texts.isBlank(rawCard)) {
            return "";
        }
        String body = stripFrontMatter(rawCard)
                .replaceAll(HTML_COMMENTS, "")
                .replaceAll(IMAGES, "")
                .replaceAll(HTML_TAGS, "")
                .replaceAll(BLANK_LINE_RUNS, "\n\n")
                .trim();
        return Texts.ellipsize(body, MAX_LENGTH);
    }

    private String stripFrontMatter(String card) {
        String trimmed = card.trim();
        if (!trimmed.startsWith(FRONT_MATTER_FENCE)) {
            return card;
        }
        int closing = trimmed.indexOf("\n" + FRONT_MATTER_FENCE, FRONT_MATTER_FENCE.length());
        if (closing < 0) {
            return card;
        }
        return trimmed.substring(closing + FRONT_MATTER_FENCE.length() + 1);
    }
}
