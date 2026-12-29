package com.ccs.localllm.model;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Publishing conventions for GGUF files on the Hub.
 *
 * <p>Not every {@code .gguf} file in a repository is a model that can be loaded:
 * <ul>
 *     <li><b>Projectors</b> ({@code mmproj-*.gguf}) hold only the image and audio encoder of a
 *     multimodal model. They are useless alone, but the model is blind and deaf without one,
 *     so a projector is downloaded together with its model.</li>
 *     <li><b>Draft heads</b> ({@code mtp-*.gguf}) speed up a larger model and cannot answer by
 *     themselves. Being tiny, they would head a size-ascending list.</li>
 *     <li><b>Shards</b> ({@code model-00001-of-00003.gguf}) are pieces of one large model.
 *     llama.cpp finds the remaining pieces by file name, which cannot survive the renaming
 *     this app applies to keep repositories apart, so a shard is never usable here.</li>
 * </ul>
 */
public final class GgufNaming {

    private static final String PROJECTOR_MARKER = "mmproj";
    private static final String DRAFT_PREFIX = "mtp-";

    /** Q8_0 is half the size of the others at no visible loss; F32 only wastes memory. */
    private static final List<String> PROJECTOR_PREFERENCE = Arrays.asList("Q8_0", "F16", "BF16");
    private static final Pattern SHARD = Pattern.compile("-\\d{5}-of-\\d{5}\\.gguf$");

    private GgufNaming() {
    }

    public static boolean isProjector(String fileName) {
        return lower(fileName).contains(PROJECTOR_MARKER);
    }

    /** Orders a repository's projectors, the one to use first. */
    public static int projectorRank(ModelFile projector) {
        int rank = PROJECTOR_PREFERENCE.indexOf(projector.quantization());
        return rank >= 0 ? rank : PROJECTOR_PREFERENCE.size();
    }

    private static boolean isDraftHead(String fileName) {
        String path = lower(fileName);
        return path.substring(path.lastIndexOf('/') + 1).startsWith(DRAFT_PREFIX);
    }

    public static boolean isShard(String fileName) {
        return SHARD.matcher(lower(fileName)).find();
    }

    /** True only for files that llama.cpp can load on their own. */
    public static boolean isStandaloneModel(String fileName) {
        return LocalFileNames.isGguf(fileName)
                && !isProjector(fileName)
                && !isDraftHead(fileName)
                && !isShard(fileName);
    }

    private static String lower(String fileName) {
        return fileName == null ? "" : fileName.toLowerCase(Locale.ROOT);
    }
}
