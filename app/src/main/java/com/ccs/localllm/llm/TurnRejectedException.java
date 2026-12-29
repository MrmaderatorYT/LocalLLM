package com.ccs.localllm.llm;

/** The model is fine, but this particular message cannot be processed. */
public final class TurnRejectedException extends EngineException {

    public enum Reason {

        /** The message does not fit next to the conversation, even after trimming it. */
        CONTEXT_FULL,

        /** The photo or recording could not be decoded. */
        MEDIA_UNREADABLE,

        /** The model cannot see images, or cannot hear audio. */
        MEDIA_UNSUPPORTED,

        /** The model only reads photos, so there is nothing it could do with bare text. */
        PHOTO_REQUIRED,

        /** The model only transcribes audio, so there is nothing it could do with bare text. */
        RECORDING_REQUIRED
    }

    private final Reason rejection;

    public TurnRejectedException(Reason rejection) {
        super("Turn rejected: " + rejection);
        this.rejection = rejection;
    }

    public Reason rejection() {
        return rejection;
    }
}
