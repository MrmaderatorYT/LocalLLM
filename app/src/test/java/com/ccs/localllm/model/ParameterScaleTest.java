package com.ccs.localllm.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Checks the parameter-count heuristic against repository names seen on the Hub. */
public class ParameterScaleTest {

    private static final double PRECISION = 0.001;

    @Test
    public void readsPlainParameterCount() {
        assertEquals(8, ParameterScale.parseBillions("Meta-Llama-3.1-8B-Instruct-GGUF"), PRECISION);
        assertEquals(4, ParameterScale.parseBillions("Qwen3-4b-abliterated"), PRECISION);
        assertEquals(1.5, ParameterScale.parseBillions("Qwen2.5-1.5B-Instruct-GGUF"), PRECISION);
    }

    @Test
    public void ignoresVersionNumbersThatAreNotParameterCounts() {
        // "3.1" and "2.5" are versions; only the token followed by B counts.
        assertEquals(8, ParameterScale.parseBillions("Llama-3.1-8B"), PRECISION);
        assertEquals(27, ParameterScale.parseBillions("Qwen3.6-27B-Uncensored-Heretic"), PRECISION);
    }

    @Test
    public void takesTotalParametersOfMixtureOfExpertsModels() {
        // A4B counts only the active experts; the file still holds all 26B.
        assertEquals(26, ParameterScale.parseBillions("gemma-4-26B-A4B-it-abliterated-GGUF"), PRECISION);
        assertEquals(56, ParameterScale.parseBillions("Mixtral-8x7B-Instruct-v0.1-GGUF"), PRECISION);
    }

    @Test
    public void reportsUnknownWhenTheNameCarriesNoSize() {
        assertFalse(ParameterScale.isKnown(ParameterScale.parseBillions("dolphin-mistral-venice")));
        assertFalse(ParameterScale.isKnown(ParameterScale.parseBillions("")));
        assertFalse(ParameterScale.isKnown(ParameterScale.parseBillions(null)));
    }

    @Test
    public void doesNotMistakeQuantisationLabelsForSizes() {
        assertFalse(ParameterScale.isKnown(ParameterScale.parseBillions("model-Q4_K_M")));
        assertFalse(ParameterScale.isKnown(ParameterScale.parseBillions("model-IQ2_M-bf16")));
        assertTrue(ParameterScale.isKnown(ParameterScale.parseBillions("model-3B-Q4_K_M")));
    }
}
