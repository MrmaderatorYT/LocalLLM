package com.ccs.localllm.ui.common;

import android.content.Context;
import android.graphics.Color;

import com.google.android.material.color.MaterialColors;

/**
 * Resolves Material 3 colour roles from the current theme, hiding the fact that the
 * attributes are split between AppCompat and the Material Components library.
 */
public final class ThemeColors {

    private ThemeColors() {
    }

    public static int primary(Context context) {
        return of(context, androidx.appcompat.R.attr.colorPrimary, Color.BLUE);
    }

    public static int onSurface(Context context) {
        return of(context, com.google.android.material.R.attr.colorOnSurface, Color.BLACK);
    }

    public static int onSurfaceVariant(Context context) {
        return of(context, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.DKGRAY);
    }

    public static int outlineVariant(Context context) {
        return of(context, com.google.android.material.R.attr.colorOutlineVariant, Color.GRAY);
    }

    public static int surfaceContainerHighest(Context context) {
        return of(context, com.google.android.material.R.attr.colorSurfaceContainerHighest, Color.LTGRAY);
    }

    private static int of(Context context, int attribute, int fallback) {
        return MaterialColors.getColor(context, attribute, fallback);
    }
}
