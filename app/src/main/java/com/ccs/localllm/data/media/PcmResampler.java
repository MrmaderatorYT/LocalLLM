package com.ccs.localllm.data.media;

import java.io.IOException;

/**
 * Converts interleaved PCM of any rate and channel count to mono at {@link WavFile#SAMPLE_RATE}.
 *
 * <p>Every output sample is the average of the input it spans. That is a mild low-pass filter,
 * enough to keep hiss above the new range from folding back into speech.
 */
final class PcmResampler {

    interface Output {
        void write(short[] samples, int offset, int count) throws IOException;
    }

    private final int channels;
    /** Input frames per output sample. */
    private final double step;
    private final Output output;
    private final short[] buffer = new short[4096];

    private int buffered;
    private double sum;
    private double weight;

    PcmResampler(int sampleRate, int channels, Output output) {
        this.channels = channels;
        this.step = (double) sampleRate / WavFile.SAMPLE_RATE;
        this.output = output;
    }

    /** @param samples interleaved, {@code count} values in total. */
    void feed(short[] samples, int count) throws IOException {
        for (int i = 0; i + channels <= count; i += channels) {
            int mixed = 0;
            for (int channel = 0; channel < channels; channel++) {
                mixed += samples[i + channel];
            }
            addFrame((double) mixed / channels);
        }
    }

    void finish() throws IOException {
        flush();
    }

    private void addFrame(double value) throws IOException {
        double remaining = 1;
        while (weight + remaining >= step) {
            double part = step - weight;
            emit((sum + value * part) / step);
            remaining -= part;
            sum = 0;
            weight = 0;
        }
        sum += value * remaining;
        weight += remaining;
    }

    private void emit(double value) throws IOException {
        if (buffered == buffer.length) {
            flush();
        }
        buffer[buffered++] = (short) Math.round(value);
    }

    private void flush() throws IOException {
        output.write(buffer, 0, buffered);
        buffered = 0;
    }
}
