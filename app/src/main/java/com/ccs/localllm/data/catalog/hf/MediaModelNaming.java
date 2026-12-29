package com.ccs.localllm.data.catalog.hf;

import com.ccs.localllm.model.MediaFilter;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Recognises models that work with photos or speech in this app.
 *
 * <p>The Hub's own tags are no help here. Most speech models published as GGUF are made for
 * other programs and llama.cpp cannot open them, while several that do work carry no tag at
 * all. The llama.cpp team publishes ready-made pairs of a model and its projector, so the
 * filters pick from that account: the names below are the ones small enough for a phone and
 * supported by the bundled engine.
 */
final class MediaModelNaming {

    /** Account of the llama.cpp team. */
    static final String PUBLISHER = "ggml-org";

    private static final List<String> SPEECH = Arrays.asList(
            "qwen3-asr", "gemma-4-e2b", "gemma-4-e4b", "voxtral-mini-3b", "ultravox-v0_5-llama-3_2");

    private static final List<String> PHOTOS = Arrays.asList(
            "glm-ocr", "lightonocr", "hunyuanocr", "qwen3.5-0.8b", "qwen3.5-4b", "qwen3-vl-2b",
            "gemma-4-e2b", "gemma-4-e4b", "gemma-3-4b", "smolvlm", "minicpm-v-4.6",
            "internvl3-1b", "internvl3-2b");

    private MediaModelNaming() {
    }

    static boolean matches(String repositoryName, MediaFilter filter) {
        String name = repositoryName.toLowerCase(Locale.ROOT);
        for (String prefix : filter == MediaFilter.SPEECH ? SPEECH : PHOTOS) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
