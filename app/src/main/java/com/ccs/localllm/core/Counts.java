package com.ccs.localllm.core;

import java.util.Locale;

/** Compact counters, e.g. {@code 128K} or {@code 1.2M}. */
public final class Counts {

    private static final long THOUSAND = 1000L;
    private static final String[] SUFFIXES = {"", "K", "M", "B"};

    private Counts() {
    }

    public static String compact(long value) {
        if (value < THOUSAND) {
            return String.valueOf(Math.max(0, value));
        }
        double scaled = value;
        int suffix = 0;
        while (scaled >= THOUSAND && suffix < SUFFIXES.length - 1) {
            scaled /= THOUSAND;
            suffix++;
        }
        String pattern = scaled >= 10 ? "%.0f%s" : "%.1f%s";
        return String.format(Locale.US, pattern, scaled, SUFFIXES[suffix]);
    }
}
