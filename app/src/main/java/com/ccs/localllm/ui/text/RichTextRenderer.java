package com.ccs.localllm.ui.text;

import android.widget.TextView;

/** Draws assistant answers, either as a rich document or as raw text. */
public interface RichTextRenderer {

    /** Parses Markdown (with LaTeX) and applies it to {@code target}. */
    void render(TextView target, String markdown);

    /** Shows text verbatim — used while tokens are still streaming in. */
    void renderPlain(TextView target, String text);
}
