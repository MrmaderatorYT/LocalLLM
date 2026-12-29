package com.ccs.localllm.data.media;

import java.io.IOException;

/** A chosen photo or recording cannot be turned into an attachment. */
public final class MediaImportException extends IOException {

    public enum Reason {

        /** Damaged, or a format Android has no decoder for. */
        UNREADABLE,

        /** Longer than {@link AudioImporter#MAX_MINUTES}. */
        TOO_LONG
    }

    private final Reason reason;

    MediaImportException(Reason reason, Throwable cause) {
        super(reason.name(), cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
