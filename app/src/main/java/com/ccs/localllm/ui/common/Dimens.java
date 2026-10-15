package com.ccs.localllm.ui.common;

import android.content.Context;
import android.util.TypedValue;

/** Density conversions, so layout constants stay readable in code. */
public final class Dimens {

    private Dimens() {
    }

    public static int dp(Context context, float dp) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp,
                context.getResources().getDisplayMetrics()));
    }

    public static float sp(Context context, float sp) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp,
                context.getResources().getDisplayMetrics());
    }
}
