package com.ccs.localllm.data.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * The response limit shares the context with the prompt. A limit that fills the whole context
 * makes the runtime discard the conversation in the middle of the answer.
 */
public class ResponseTokenCapTest {

    @Test
    public void leavesRoomForThePromptOnASmallContext() {
        assertEquals(1152, AppSettings.responseTokenCap(1536));
    }

    @Test
    public void staysWithinTheSliderRangeOnALargeContext() {
        assertEquals(AppSettings.MAX_RESPONSE_TOKENS, AppSettings.responseTokenCap(8192));
    }

    @Test
    public void neverFallsBelowTheSmallestStep() {
        assertEquals(AppSettings.MIN_RESPONSE_TOKENS, AppSettings.responseTokenCap(256));
        assertEquals(AppSettings.MIN_RESPONSE_TOKENS, AppSettings.responseTokenCap(0));
    }

    @Test
    public void landsOnAStepSoTheSliderAccceptsIt() {
        for (int context = 512; context <= 8192; context += 128) {
            int cap = AppSettings.responseTokenCap(context);
            assertEquals(0, (cap - AppSettings.MIN_RESPONSE_TOKENS) % AppSettings.RESPONSE_TOKENS_STEP);
            assertTrue(cap <= Math.max(AppSettings.MIN_RESPONSE_TOKENS, context));
        }
    }
}
