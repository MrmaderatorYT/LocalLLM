package com.ccs.localllm.ui.chat;

import java.util.Locale;

/** Formats the length of a recording as {@code m:ss}. */
final class Durations {

    private Durations() {
    }

    static String format(long millis) {
        long seconds = millis / 1000;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }
}
