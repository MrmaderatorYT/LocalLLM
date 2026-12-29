package com.ccs.localllm.llm;

import com.ccs.localllm.model.Attachment;

/** Which attachments the loaded model understands. */
public final class MediaSupport {

    public static final MediaSupport NONE = new MediaSupport(false, false);

    private final boolean vision;
    private final boolean audio;

    public MediaSupport(boolean vision, boolean audio) {
        this.vision = vision;
        this.audio = audio;
    }

    public boolean vision() {
        return vision;
    }

    public boolean audio() {
        return audio;
    }

    public boolean any() {
        return vision || audio;
    }

    public boolean accepts(Attachment attachment) {
        return attachment.isImage() ? vision : audio;
    }
}
