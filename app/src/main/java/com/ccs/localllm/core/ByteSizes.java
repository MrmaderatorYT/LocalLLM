package com.ccs.localllm.core;

import java.util.Locale;

/** Human-readable byte counts, e.g. {@code 1.24 GB}. */
public final class ByteSizes {

    private static final long KB = 1024L;
    private static final String[] UNITS = {"B", "KB", "MB", "GB", "TB"};

    private ByteSizes() {
    }

    public static String format(long bytes) {
        if (bytes <= 0) {
            return "—";
        }
        int unit = 0;
        double value = bytes;
        while (value >= KB && unit < UNITS.length - 1) {
            value /= KB;
            unit++;
        }
        String pattern = value >= 100 || unit == 0 ? "%.0f %s" : "%.2f %s";
        return String.format(Locale.US, pattern, value, UNITS[unit]);
    }

    public static String formatSpeed(double bytesPerSecond) {
        return format((long) bytesPerSecond) + "/s";
    }
}
