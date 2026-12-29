package com.ccs.localllm.ui.chat;

import android.media.MediaPlayer;

import com.ccs.localllm.model.Attachment;

import java.io.IOException;

/** Plays one recording at a time; asking for the one that is playing stops it. */
final class RecordingPlayer {

    private MediaPlayer player;
    private String playing;

    /** @return false when the file cannot be played, usually because it is gone. */
    boolean toggle(Attachment recording) {
        String name = recording.file().getName();
        boolean same = name.equals(playing);
        stop();
        if (same) {
            return true;
        }
        MediaPlayer next = new MediaPlayer();
        try {
            next.setDataSource(recording.file().getAbsolutePath());
            next.prepare();
        } catch (IOException | IllegalStateException unplayable) {
            next.release();
            return false;
        }
        next.setOnCompletionListener(finished -> stop());
        next.start();
        player = next;
        playing = name;
        return true;
    }

    void stop() {
        if (player != null) {
            player.release();
            player = null;
        }
        playing = null;
    }
}
