package com.ccs.localllm.model;

import java.io.File;

/** A photo or a recording sent with a message, already converted to a format the engine reads. */
public final class Attachment {

    public enum Type {
        /** JPEG. */
        IMAGE,
        /** Mono 16 kHz WAV. */
        AUDIO
    }

    private final Type type;
    private final File file;

    public Attachment(Type type, File file) {
        this.type = type;
        this.file = file;
    }

    public Type type() {
        return type;
    }

    public File file() {
        return file;
    }

    public boolean isImage() {
        return type == Type.IMAGE;
    }

    public boolean isAudio() {
        return type == Type.AUDIO;
    }
}
