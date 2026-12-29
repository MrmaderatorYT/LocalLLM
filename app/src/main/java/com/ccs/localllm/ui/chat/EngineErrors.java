package com.ccs.localllm.ui.chat;

import android.content.ActivityNotFoundException;
import android.content.Context;

import com.ccs.localllm.R;
import com.ccs.localllm.data.media.AudioImporter;
import com.ccs.localllm.data.media.MediaImportException;
import com.ccs.localllm.llm.EngineException;
import com.ccs.localllm.llm.ModelLoadFailure;
import com.ccs.localllm.llm.TurnRejectedException;

/** Turns an engine failure into an explanation the user can act on. */
final class EngineErrors {

    private EngineErrors() {
    }

    static String describe(Context context, Throwable error) {
        if (error instanceof TurnRejectedException) {
            return context.getString(explanationFor(((TurnRejectedException) error).rejection()));
        }
        if (error instanceof MediaImportException) {
            return ((MediaImportException) error).reason() == MediaImportException.Reason.TOO_LONG
                    ? context.getString(R.string.media_too_long, AudioImporter.MAX_MINUTES)
                    : context.getString(R.string.media_unreadable);
        }
        if (error instanceof ActivityNotFoundException) {
            return context.getString(R.string.media_no_app);
        }
        if (error instanceof EngineException) {
            Integer explanation = explanationFor(((EngineException) error).reason());
            if (explanation != null) {
                return context.getString(explanation);
            }
        }
        String message = error.getMessage();
        return message == null ? error.getClass().getSimpleName() : message;
    }

    private static int explanationFor(TurnRejectedException.Reason reason) {
        switch (reason) {
            case CONTEXT_FULL:
                return R.string.turn_error_context_full;
            case MEDIA_UNSUPPORTED:
                return R.string.turn_error_media_unsupported;
            case PHOTO_REQUIRED:
                return R.string.turn_error_photo_required;
            case RECORDING_REQUIRED:
                return R.string.turn_error_recording_required;
            default:
                return R.string.media_unreadable;
        }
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
