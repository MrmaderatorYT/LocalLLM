package com.ccs.localllm.model;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Guards the rule that caused a downloaded file to fail with a bare "code 1": the smallest
 * files in a multimodal repository are vision projectors, not models.
 */
public class GgufNamingTest {

    @Test
    public void rejectsVisionProjectors() {
        assertTrue(GgufNaming.isVisionProjector("Qwen3-VL-8B-Instruct-abliterated.mmproj-Q8_0.gguf"));
        assertTrue(GgufNaming.isVisionProjector("mmproj-model-f16.gguf"));
        assertFalse(GgufNaming.isStandaloneModel("Qwen3-VL-8B-Instruct.mmproj-f16.gguf"));
    }

    @Test
    public void rejectsShardsOfSplitModels() {
        assertTrue(GgufNaming.isShard("Llama-3.3-70B-Q4_K_M-00001-of-00002.gguf"));
        assertFalse(GgufNaming.isStandaloneModel("Llama-3.3-70B-Q4_K_M-00002-of-00002.gguf"));
    }

    @Test
    public void acceptsOrdinaryWeightFiles() {
        assertTrue(GgufNaming.isStandaloneModel("google_gemma-3-1b-it-Q4_K_M.gguf"));
        assertTrue(GgufNaming.isStandaloneModel("Qwen3-VL-8B-Instruct-abliterated.Q2_K.gguf"));
    }

    @Test
    public void rejectsNonGgufFiles() {
        assertFalse(GgufNaming.isStandaloneModel("README.md"));
        assertFalse(GgufNaming.isStandaloneModel("config.json"));
    }
}
