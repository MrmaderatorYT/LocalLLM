package com.ccs.localllm.data.media;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Cuts a long recording into pieces a phone-sized context can hold.
 *
 * <p>Speech encoders work on half-minute windows, so that is the target length. The cut goes to
 * the quietest moment of the last few seconds of a window: cutting mid-word loses the word.
 */
public final class AudioSegmenter {

    static final int MAX_SEGMENT_SAMPLES = 30 * WavFile.SAMPLE_RATE;
    /** Recordings up to this long are not cut. */
    public static final long MAX_SEGMENT_MILLIS = MAX_SEGMENT_SAMPLES * 1000L / WavFile.SAMPLE_RATE;

    private static final int SEARCH_SAMPLES = 8 * WavFile.SAMPLE_RATE;
    private static final int FRAME_SAMPLES = WavFile.SAMPLE_RATE / 5;

    /** Handles one piece; the file is deleted afterwards. */
    public interface SegmentConsumer<E extends Exception> {

        /** @return false to skip the remaining pieces. */
        boolean accept(File segment, int index, int count) throws E;
    }

    private AudioSegmenter() {
    }

    /** Passes a short recording through untouched, a long one piece by piece. */
    public static <E extends Exception> void forEach(File wav, File workDirectory,
                                                     SegmentConsumer<E> consumer)
            throws IOException, E {
        List<Long> cuts = cutPoints(wav);
        int count = cuts.size() - 1;
        if (count <= 1) {
            consumer.accept(wav, 0, 1);
            return;
        }
        File segment = File.createTempFile("segment", ".wav", workDirectory);
        try {
            for (int i = 0; i < count; i++) {
                copy(wav, cuts.get(i), cuts.get(i + 1), segment);
                if (!consumer.accept(segment, i, count)) {
                    return;
                }
            }
        } finally {
            segment.delete();
        }
    }

    /** Sample offsets of the piece boundaries, including the start and the end. */
    static List<Long> cutPoints(File wav) throws IOException {
        long total = Math.max(0, wav.length() - WavFile.HEADER_BYTES) / WavFile.BYTES_PER_SAMPLE;
        List<Long> cuts = new ArrayList<>();
        cuts.add(0L);
        try (RandomAccessFile input = new RandomAccessFile(wav, "r")) {
            long start = 0;
            while (total - start > MAX_SEGMENT_SAMPLES) {
                start = quietestPoint(input, start + MAX_SEGMENT_SAMPLES - SEARCH_SAMPLES);
                cuts.add(start);
            }
        }
        cuts.add(total);
        return cuts;
    }

    private static long quietestPoint(RandomAccessFile input, long from) throws IOException {
        short[] samples = read(input, from, SEARCH_SAMPLES);
        int quietest = 0;
        long lowestEnergy = Long.MAX_VALUE;
        for (int frame = 0; frame + FRAME_SAMPLES <= samples.length; frame += FRAME_SAMPLES / 2) {
            long energy = 0;
            for (int i = frame; i < frame + FRAME_SAMPLES; i++) {
                energy += (long) samples[i] * samples[i];
            }
            // On a tie the later frame wins, which keeps the pieces long.
            if (energy <= lowestEnergy) {
                lowestEnergy = energy;
                quietest = frame;
            }
        }
        return from + quietest + FRAME_SAMPLES / 2;
    }

    private static void copy(File wav, long from, long to, File target) throws IOException {
        try (RandomAccessFile input = new RandomAccessFile(wav, "r");
             WavFile.Writer writer = new WavFile.Writer(target)) {
            short[] samples = read(input, from, (int) (to - from));
            writer.write(samples, 0, samples.length);
        }
    }

    private static short[] read(RandomAccessFile input, long fromSample, int count)
            throws IOException {
        byte[] bytes = new byte[count * WavFile.BYTES_PER_SAMPLE];
        input.seek(WavFile.HEADER_BYTES + fromSample * WavFile.BYTES_PER_SAMPLE);
        input.readFully(bytes);
        short[] samples = new short[count];
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
        return samples;
    }
}
