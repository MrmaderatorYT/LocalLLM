package com.ccs.localllm.ui.text;

import android.content.Context;
import android.graphics.Typeface;

import androidx.annotation.NonNull;

import com.ccs.localllm.ui.common.Dimens;
import com.ccs.localllm.ui.common.ThemeColors;

import io.noties.markwon.AbstractMarkwonPlugin;
import io.noties.markwon.core.MarkwonTheme;

/** Maps Markdown decorations onto the Material 3 colour roles of the host activity. */
final class M3MarkdownTheme extends AbstractMarkwonPlugin {

    private final Context context;

    M3MarkdownTheme(Context context) {
        this.context = context;
    }

    int formulaColor() {
        return ThemeColors.onSurface(context);
    }

    @Override
    public void configureTheme(@NonNull MarkwonTheme.Builder builder) {
        int codeBackground = ThemeColors.surfaceContainerHighest(context);
        int onSurface = ThemeColors.onSurface(context);
        int accent = ThemeColors.primary(context);
        int outline = ThemeColors.outlineVariant(context);

        builder.linkColor(accent)
                .codeTypeface(Typeface.MONOSPACE)
                .codeTextColor(onSurface)
                .codeBackgroundColor(codeBackground)
                .codeBlockTextColor(onSurface)
                .codeBlockBackgroundColor(codeBackground)
                .codeBlockMargin(Dimens.dp(context, 8))
                .blockQuoteColor(accent)
                .blockQuoteWidth(Dimens.dp(context, 3))
                .blockMargin(Dimens.dp(context, 12))
                .bulletWidth(Dimens.dp(context, 5))
                .headingBreakColor(outline)
                .headingBreakHeight(Dimens.dp(context, 1))
                .thematicBreakColor(outline)
                .thematicBreakHeight(Dimens.dp(context, 1));
    }
}
