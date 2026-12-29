package com.ccs.localllm.model;

/** Narrows the catalogue to models that take something besides text. */
public enum MediaFilter {

    ANY,

    /** Describe photos and read text from them. */
    PHOTOS,

    /** Transcribe recordings and understand speech. */
    SPEECH
}
