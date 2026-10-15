package com.ccs.localllm.model;

import java.util.Locale;

/** A single downloadable GGUF weight file inside a Hugging Face repository. */
public final class ModelFile {

    private final String path;
    private final long sizeBytes;

    public ModelFile(String path, long sizeBytes) {
        this.path = path;
        this.sizeBytes = sizeBytes;
    }

    /** Path inside the repository, e.g. {@code Q4_K_M/model-00001-of-00002.gguf}. */
    public String path() {
        return path;
    }

    public long sizeBytes() {
        return sizeBytes;
    }

    public String fileName() {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    /**
     * Quantisation label parsed from the file name, e.g. {@code Q4_K_M}.
     * Empty when the name does not follow the community convention.
     */
    public String quantization() {
        String name = fileName();
        if (LocalFileNames.isGguf(name)) {
            name = name.substring(0, name.length() - LocalFileNames.GGUF_SUFFIX.length());
        }
        String[] parts = name.split("[.\\-_]");
        for (int i = parts.length - 1; i >= 0; i--) {
            if (isQuantizationToken(parts[i])) {
                return joinQuantization(parts, i);
            }
        }
        return "";
    }

    /**
     * True for full-precision weights ({@code F16}, {@code BF16}, {@code F32}).
     *
     * <p>These carry two to four bytes per parameter instead of well under one, so they are
     * several times larger and correspondingly slower than a {@code Q4_K_M} build of the same
     * model — on a phone the difference is between a usable assistant and a stalled one.
     */
    public boolean isUnquantised() {
        String label = quantization();
        return label.equals("F16") || label.equals("BF16") || label.equals("F32");
    }

    private static String joinQuantization(String[] parts, int start) {
        StringBuilder label = new StringBuilder(parts[start].toUpperCase(Locale.ROOT));
        for (int i = start + 1; i < parts.length; i++) {
            String part = parts[i].toUpperCase(Locale.ROOT);
            if (part.length() > 2 || part.isEmpty()) {
                break;
            }
            label.append('_').append(part);
        }
        return label.toString();
    }

    private static boolean isQuantizationToken(String part) {
        if (part.length() < 2) {
            return false;
        }
        char first = Character.toUpperCase(part.charAt(0));
        boolean quantPrefix = (first == 'Q' || first == 'F' || first == 'I' || first == 'B')
                && Character.isDigit(part.charAt(1));
        return quantPrefix;
    }
}
