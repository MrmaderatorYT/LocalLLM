package com.ccs.localllm.ui.text;

import android.content.Context;
import android.util.Log;
import android.widget.TextView;

import com.ccs.localllm.ui.common.Dimens;

import io.noties.markwon.Markwon;
import io.noties.markwon.SoftBreakAddsNewLinePlugin;
import io.noties.markwon.ext.latex.JLatexMathPlugin;
import io.noties.markwon.ext.strikethrough.StrikethroughPlugin;
import io.noties.markwon.ext.tables.TablePlugin;
import io.noties.markwon.ext.tasklist.TaskListPlugin;
import io.noties.markwon.inlineparser.MarkwonInlineParserPlugin;
import io.noties.markwon.linkify.LinkifyPlugin;

/**
 * Renders the assistant's Notion-style answers: headings, lists, checklists, quotes,
 * fenced code, tables and LaTeX formulas.
 *
 * <p>Built against the host activity so Material You colours match the surrounding UI.
 * Construction is lazy because the LaTeX engine is expensive to initialise and most
 * chats never need it.
 */
public final class MarkwonRichTextRenderer implements RichTextRenderer {

    private static final String TAG = "RichText";
    private static final float LATEX_TEXT_SIZE_SP = 16f;

    private final Context context;

    private Markwon markwon;

    public MarkwonRichTextRenderer(Context context) {
        this.context = context;
    }

    @Override
    public void render(TextView target, String markdown) {
        markwon().setMarkdown(target, markdown);
    }

    @Override
    public void renderPlain(TextView target, String text) {
        target.setText(text);
    }

    private Markwon markwon() {
        if (markwon == null) {
            markwon = build();
        }
        return markwon;
    }

    private Markwon build() {
        M3MarkdownTheme theme = new M3MarkdownTheme(context);
        return Markwon.builder(context)
                .usePlugin(theme)
                // The inline parser plugin is what enables `$...$` formulas inside a sentence.
                .usePlugin(MarkwonInlineParserPlugin.create())
                // Models mean a line break when they write one, and so does recognised text.
                .usePlugin(SoftBreakAddsNewLinePlugin.create())
                .usePlugin(StrikethroughPlugin.create())
                .usePlugin(TablePlugin.create(context))
                .usePlugin(TaskListPlugin.create(context))
                .usePlugin(LinkifyPlugin.create())
                .usePlugin(latexPlugin(theme))
                .build();
    }

    private JLatexMathPlugin latexPlugin(M3MarkdownTheme theme) {
        float textSize = Dimens.sp(context, LATEX_TEXT_SIZE_SP);
        return JLatexMathPlugin.create(textSize, builder -> {
            builder.inlinesEnabled(true);
            builder.blocksEnabled(true);
            builder.theme().textColor(theme.formulaColor());
            // Local models emit invalid LaTeX often enough that a crash is not acceptable.
            builder.errorHandler((latex, error) -> {
                Log.w(TAG, "Skipping malformed LaTeX: " + latex, error);
                return null;
            });
        });
    }
}
