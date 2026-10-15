package com.ccs.localllm.model;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Publishing conventions for GGUF files on the Hub.
 *
 * <p>Not every {@code .gguf} file in a repository is a model that can be loaded:
 * <ul>
 *     <li><b>Vision projectors</b> ({@code mmproj-*.gguf}) hold only the image encoder of a
 *     multimodal model. They are the smallest files in the repository, so a
 *     size-ascending list puts them first — and loading one fails outright.</li>
 *     <li><b>Shards</b> ({@code model-00001-of-00003.gguf}) are pieces of one large model.
 *     llama.cpp finds the remaining pieces by file name, which cannot survive the renaming
 *     this app applies to keep repositories apart, so a shard is never usable here.</li>
 * </ul>
 */
public final class GgufNaming {

    private static final String PROJECTOR_MARKER = "mmproj";
    private static final Pattern SHARD = Pattern.compile("-\\d{5}-of-\\d{5}\\.gguf$");

    private GgufNaming() {
    }

    public static boolean isVisionProjector(String fileName) {
        return lower(fileName).contains(PROJECTOR_MARKER);
    }

    public static boolean isShard(String fileName) {
        return SHARD.matcher(lower(fileName)).find();
    }

    /** True only for files that llama.cpp can load on their own. */
    public static boolean isStandaloneModel(String fileName) {
        return LocalFileNames.isGguf(fileName)
                && !isVisionProjector(fileName)
                && !isShard(fileName);
    }

    private static String lower(String fileName) {
        return fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
    }
}
