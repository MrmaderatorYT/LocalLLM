package com.ccs.localllm.data.media;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Random;

public class SpeechDetectorTest {

    private final SpeechDetector detector = new SpeechDetector();
    private final Random random = new Random(1);

    @Test
    public void phraseEndsAfterAPauseButNotBetweenWords() {
        noise(100, 1000);
        noise(4000, 800);
        noise(100, 500);
        assertTrue(detector.hasSpeech());
        assertFalse("a gap between words is not the end", detector.isPhraseOver());
        noise(4000, 800);
        noise(100, 1500);
        assertTrue(detector.isPhraseOver());
    }

    @Test
    public void silenceIsReportedOnlyWhenNobodySpoke() {
        noise(100, 7000);
        assertFalse(detector.isSilent());
        noise(100, 2000);
        assertTrue(detector.isSilent());
        assertFalse(detector.hasSpeech());
    }

    @Test
    public void aClickIsNotSpeech() {
        noise(100, 500);
        noise(15_000, 40);
        noise(100, 500);
        assertFalse(detector.hasSpeech());
    }

    @Test
    public void speechIsHeardOverSteadyNoise() {
        noise(300, 3000);
        noise(5000, 1000);
        noise(300, 1500);
        assertTrue(detector.isPhraseOver());
    }

    private void noise(int amplitude, int millis) {
        short[] samples = new short[WavFile.SAMPLE_RATE / 1000 * millis];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = (short) (random.nextInt(2 * amplitude) - amplitude);
        }
        detector.feed(samples, samples.length);
    }
}
