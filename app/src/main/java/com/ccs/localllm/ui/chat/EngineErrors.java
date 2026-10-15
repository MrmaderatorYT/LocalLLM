package com.ccs.localllm.ui.chat;

import android.content.Context;

import com.ccs.localllm.R;
import com.ccs.localllm.llm.EngineException;
import com.ccs.localllm.llm.ModelLoadFailure;

/** Turns an engine failure into an explanation the user can act on. */
final class EngineErrors {

    private EngineErrors() {
    }

    static String describe(Context context, Throwable error) {
        if (error instanceof EngineException) {
            Integer explanation = explanationFor(((EngineException) error).reason());
            if (explanation != null) {
                return context.getString(explanation);
            }
        }
        String message = error.getMessage();
        return message == null ? error.getClass().getSimpleName() : message;
    }

    private static Integer explanationFor(ModelLoadFailure reason) {
        switch (reason) {
            case FILE_MISSING:
                return R.string.load_error_file_missing;
            case FILE_EMPTY:
                return R.string.load_error_file_empty;
            case LFS_POINTER:
                return R.string.load_error_lfs_pointer;
            case NOT_GGUF:
                return R.string.load_error_not_gguf;
            case NOT_A_STANDALONE_MODEL:
                return R.string.load_error_not_standalone;
            case UNSUPPORTED_MODEL:
                return R.string.load_error_unsupported;
            case CONTEXT_FAILED:
                return R.string.load_error_context;
            default:
                return null;
        }
    }
}
