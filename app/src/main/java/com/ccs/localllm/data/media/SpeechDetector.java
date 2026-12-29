package com.ccs.localllm.data.media;

/**
 * Tells when someone started and finished talking, from loudness alone.
 *
 * <p>The threshold follows the background noise, so the same code works in a quiet room and in
 * a car. A phrase counts as finished after a pause longer than the ones between words.
 */
final class SpeechDetector {

    private static final int FRAME_SAMPLES = WavFile.SAMPLE_RATE / 50;
    private static final int FRAMES_TO_START = 6;
    private static final int FRAMES_TO_END = 60;
    private static final int FRAMES_OF_SILENCE = 400;

    private static final double INITIAL_NOISE = 150;
    private static final double MIN_THRESHOLD = 350;
    private static final double THRESHOLD_FACTOR = 2.8;

    private double noise = INITIAL_NOISE;
    private double frameEnergy;
    private int frameSize;
    private int loudFrames;
    private int quietFrames;
    private boolean speaking;

    void feed(short[] samples, int count) {
        for (int i = 0; i < count; i++) {
            frameEnergy += (double) samples[i] * samples[i];
            if (++frameSize == FRAME_SAMPLES) {
                acceptFrame(Math.sqrt(frameEnergy / FRAME_SAMPLES));
                frameEnergy = 0;
                frameSize = 0;
            }
        }
    }

    boolean hasSpeech() {
        return speaking;
    }

    /** Someone talked and then stopped. */
    boolean isPhraseOver() {
        return speaking && quietFrames >= FRAMES_TO_END;
    }

    /** Nobody said anything for several seconds. */
    boolean isSilent() {
        return !speaking && quietFrames >= FRAMES_OF_SILENCE;
    }

    private void acceptFrame(double loudness) {
        if (loudness > Math.max(MIN_THRESHOLD, noise * THRESHOLD_FACTOR)) {
            loudFrames++;
            if (loudFrames >= FRAMES_TO_START) {
                speaking = true;
                quietFrames = 0;
            }
            return;
        }
        loudFrames = 0;
        quietFrames++;
        // Falls quickly and rises slowly, so a soft voice is not mistaken for noise.
        noise += (loudness - noise) * (loudness < noise ? 0.2 : 0.02);
    }
}
