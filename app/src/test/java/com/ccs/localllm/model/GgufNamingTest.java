package com.ccs.localllm.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Guards the rule that caused a downloaded file to fail with a bare "code 1": the smallest
 * files in a multimodal repository are projectors, not models.
 */
public class GgufNamingTest {

    @Test
    public void rejectsProjectors() {
        assertTrue(GgufNaming.isProjector("Qwen3-VL-8B-Instruct-abliterated.mmproj-Q8_0.gguf"));
        assertTrue(GgufNaming.isProjector("mmproj-model-f16.gguf"));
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

    @Test
    public void rejectsDraftHeads() {
        assertFalse(GgufNaming.isStandaloneModel("mtp-gemma-4-E2B-it-Q4_0.gguf"));
        assertFalse(GgufNaming.isStandaloneModel("Q4/mtp-gemma-4-E2B-it-Q4_0.gguf"));
        assertTrue("only the file name counts",
                GgufNaming.isStandaloneModel("mtp-files/gemma-4-E2B-it-Q4_0.gguf"));
    }

    @Test
    public void prefersTheSmallestProjectorWithoutVisibleLoss() {
        assertTrue(rank("mmproj-X-Q8_0.gguf") < rank("mmproj-model-f16.gguf"));
        assertTrue(rank("mmproj-F16.gguf") < rank("mmproj-BF16.gguf"));
        assertTrue(rank("mmproj-BF16.gguf") < rank("mmproj-F32.gguf"));
    }

    @Test
    public void readsPrecisionFromTheFileName() {
        assertEquals("IQ4_XS", new ModelFile("Qwen3-8B-IQ4_XS.gguf", 1).quantization());
        assertEquals("Q4_K_M", new ModelFile("Q4/Qwen3-8B.Q4_K_M.gguf", 1).quantization());
        assertTrue(new ModelFile("Qwen3-8B-BF16.gguf", 1).isUnquantised());
        assertEquals("", new ModelFile("Qwen3-8B.gguf", 1).quantization());
    }

    private static int rank(String name) {
        return GgufNaming.projectorRank(new ModelFile(name, 1));
    }
}
