package com.ccs.localllm.core;

/** Small string helpers shared by several layers. */
public final class Texts {

    private static final String ELLIPSIS = "…";

    private Texts() {
    }

    public static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    public static String orEmpty(String value) {
        return value == null ? "" : value;
    }

    public static String ellipsize(String value, int maxLength) {
        String text = orEmpty(value).trim();
        if (text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, Math.max(0, maxLength - 1)).trim() + ELLIPSIS;
    }

    /** Collapses every whitespace run into a single space. */
    public static String singleLine(String value) {
        return orEmpty(value).replaceAll("\\s+", " ").trim();
    }
}
