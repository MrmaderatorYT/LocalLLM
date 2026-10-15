package com.ccs.localllm.model;

import java.util.Locale;

/**
 * Naming rules for downloaded weights.
 *
 * <p>Many repositories publish files with the same generic name, so the origin is
 * encoded into the local file name: {@code TheBloke-Llama-2-7B-GGUF__llama-2-7b.Q4_K_M.gguf}.
 */
public final class LocalFileNames {

    public static final String GGUF_SUFFIX = ".gguf";

    private static final String ORIGIN_SEPARATOR = "__";
    private static final String ILLEGAL_CHARS = "[^A-Za-z0-9._-]";

    private LocalFileNames() {
    }

    public static String forRepositoryFile(String repositoryId, String pathInRepository) {
        String repository = sanitize(repositoryId.replace('/', '-'));
        String fileName = sanitize(lastSegment(pathInRepository));
        return repository + ORIGIN_SEPARATOR + fileName;
    }

    /** The weight file name without the origin prefix and the {@code .gguf} suffix. */
    public static String modelTitle(String localFileName) {
        String name = localFileName;
        int separator = name.indexOf(ORIGIN_SEPARATOR);
        if (separator >= 0) {
            name = name.substring(separator + ORIGIN_SEPARATOR.length());
        }
        if (name.toLowerCase(Locale.ROOT).endsWith(GGUF_SUFFIX)) {
            name = name.substring(0, name.length() - GGUF_SUFFIX.length());
        }
        return name;
    }

    /** The Hugging Face repository the file came from, or an empty string when unknown. */
    public static String origin(String localFileName) {
        int separator = localFileName.indexOf(ORIGIN_SEPARATOR);
        if (separator <= 0) {
            return "";
        }
        return localFileName.substring(0, separator);
    }

    public static boolean isGguf(String fileName) {
        return fileName.toLowerCase(Locale.ROOT).endsWith(GGUF_SUFFIX);
    }

    private static String lastSegment(String path) {
        int slash = path.lastIndexOf('/');
        return slash < 0 ? path : path.substring(slash + 1);
    }

    private static String sanitize(String value) {
        return value.replaceAll(ILLEGAL_CHARS, "-");
    }
}
