package com.ccs.localllm.ui.chat;

import android.content.Context;

import androidx.annotation.StringRes;

import com.ccs.localllm.R;
import com.ccs.localllm.llm.prompt.ReasoningEffort;
import com.ccs.localllm.llm.prompt.ReasoningSupport;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

/**
 * Single-choice picker for how long the model should think.
 *
 * <p>Only the steps the model's own chat template understands are offered, so the list differs
 * from model to model — see {@link ReasoningSupport}.
 */
final class ReasoningEffortDialog {

    interface Listener {
        void onEffortChosen(ReasoningEffort effort);
    }

    private ReasoningEffortDialog() {
    }

    static void show(Context context, ReasoningSupport support, ReasoningEffort current,
                     Listener listener) {
        List<ReasoningEffort> options = support.options();
        String[] labels = new String[options.size()];
        for (int i = 0; i < options.size(); i++) {
            labels[i] = context.getString(labelOf(options.get(i)));
        }
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.reasoning_title)
                .setSingleChoiceItems(labels, options.indexOf(support.resolve(current)),
                        (dialog, which) -> {
                            dialog.dismiss();
                            listener.onEffortChosen(options.get(which));
                        })
                .setNegativeButton(R.string.common_cancel, null)
                .show();
    }

    @StringRes
    static int labelOf(ReasoningEffort effort) {
        switch (effort) {
            case OFF:
                return R.string.reasoning_off;
            case MINIMAL:
                return R.string.reasoning_minimal;
            case LOW:
                return R.string.reasoning_low;
            case MEDIUM:
                return R.string.reasoning_medium;
            case HIGH:
                return R.string.reasoning_high;
            case MAX:
                return R.string.reasoning_max;
            default:
                return R.string.reasoning_default;
        }
    }
}
