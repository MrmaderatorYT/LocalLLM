package com.ccs.localllm.data.catalog.hf;

import java.util.Arrays;
import java.util.List;

/**
 * The Hub has no "uncensored" tag, and the community settled on several different words for
 * the same thing. Searching one of them misses most of the others, so the filter queries all
 * of them and merges the results.
 *
 * <ul>
 *     <li>{@code abliterated} — refusal directions removed from the weights;</li>
 *     <li>{@code uncensored} — the umbrella term, usually a fine-tune on unfiltered data;</li>
 *     <li>{@code heretic} — automated refusal removal, a newer variant of abliteration;</li>
 *     <li>{@code dolphin} — the long-running unaligned fine-tune series.</li>
 * </ul>
 */
final class UncensoredNaming {

    static final List<String> TERMS =
            Arrays.asList("abliterated", "uncensored", "heretic", "dolphin");

    private UncensoredNaming() {
    }
}
