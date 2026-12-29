package com.ccs.localllm.data.media;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class PcmResamplerTest {

    @Test
    public void stereoAt48kBecomesMonoAt16k() throws IOException {
        List<Short> output = resample(48_000, 2, 48_000, 1000, 3000);
        assertEquals(16_000, output.size(), 1);
        assertEquals(2000, output.get(8000), 1);
    }

    @Test
    public void unevenRatioKeepsLengthAndLevel() throws IOException {
        List<Short> output = resample(44_100, 1, 44_100, 5000, 5000);
        assertEquals(16_000, output.size(), 1);
        assertEquals(5000, output.get(12_345), 1);
    }

    @Test
    public void lowRateIsStretched() throws IOException {
        List<Short> output = resample(8_000, 1, 8_000, -700, -700);
        assertEquals(16_000, output.size(), 2);
        assertEquals(-700, output.get(9000), 1);
    }

    /** @param even value of the samples at even positions, {@code odd} at the others. */
    private static List<Short> resample(int rate, int channels, int frames, int even, int odd)
            throws IOException {
        List<Short> output = new ArrayList<>();
        PcmResampler resampler = new PcmResampler(rate, channels, (samples, offset, count) -> {
            for (int i = 0; i < count; i++) {
                output.add(samples[offset + i]);
            }
        });
        short[] input = new short[frames * channels];
        for (int i = 0; i < input.length; i++) {
            input[i] = (short) (i % 2 == 0 ? even : odd);
        }
        // In uneven portions, the way a decoder delivers them.
        for (int start = 0; start < input.length; ) {
            int count = Math.min(input.length - start, 1024 * channels);
            short[] portion = new short[count];
            System.arraycopy(input, start, portion, 0, count);
            resampler.feed(portion, count);
            start += count;
        }
        resampler.finish();
        return output;
    }
}
