package com.ccs.localllm.model;

import com.ccs.localllm.core.Texts;

/** What the user is sending: text, an attachment, or both. */
public final class UserTurn {

    private final String text;
    private final Attachment attachment;
    private final boolean spoken;

    private UserTurn(String text, Attachment attachment, boolean spoken) {
        this.text = Texts.orEmpty(text).trim();
        this.attachment = attachment;
        this.spoken = spoken;
    }

    public static UserTurn of(String text, Attachment attachment) {
        return new UserTurn(text, attachment, false);
    }

    /** A recording in which the user talks to the assistant, as opposed to a file to transcribe. */
    public static UserTurn spoken(Attachment recording) {
        return new UserTurn("", recording, true);
    }

    public String text() {
        return text;
    }

    /** {@code null} for a plain text message. */
    public Attachment attachment() {
        return attachment;
    }

    public boolean hasAttachment() {
        return attachment != null;
    }

    public boolean isSpoken() {
        return spoken;
    }

    public boolean isEmpty() {
        return text.isEmpty() && attachment == null;
    }
}
