package com.ccs.localllm.data.media;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public class AudioSegmenterTest {

    private static final int RATE = WavFile.SAMPLE_RATE;

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void shortRecordingIsPassedThrough() throws IOException {
        File wav = recording(20, -1);
        List<File> pieces = new ArrayList<>();
        AudioSegmenter.<IOException>forEach(wav, folder.getRoot(), (segment, index, count) -> {
            assertEquals(1, count);
            return pieces.add(segment);
        });
        assertEquals(1, pieces.size());
        assertEquals(wav, pieces.get(0));
    }

    @Test
    public void longRecordingIsCutInThePauseAndLosesNothing() throws IOException {
        // Loud all the way except for half a second at 26 s.
        File wav = recording(50, 26);
        List<Long> cuts = AudioSegmenter.cutPoints(wav);
        assertEquals(3, cuts.size());
        assertTrue("cut at " + cuts.get(1), cuts.get(1) >= 26L * RATE
                && cuts.get(1) <= 26L * RATE + RATE / 2);

        long[] total = {0};
        AudioSegmenter.<IOException>forEach(wav, folder.getRoot(), (segment, index, count) -> {
            total[0] += WavFile.durationMillis(segment);
            return true;
        });
        assertEquals(50_000, total[0], 2);
    }

    @Test
    public void everyPieceFitsTheEncoderWindow() throws IOException {
        List<Long> cuts = AudioSegmenter.cutPoints(recording(200, -1));
        for (int i = 1; i < cuts.size(); i++) {
            long length = cuts.get(i) - cuts.get(i - 1);
            assertTrue(length > 0 && length <= AudioSegmenter.MAX_SEGMENT_SAMPLES);
        }
    }

    @Test
    public void consumerCanStopEarly() throws IOException {
        int[] calls = {0};
        AudioSegmenter.<IOException>forEach(recording(100, -1), folder.getRoot(),
                (segment, index, count) -> {
                    calls[0]++;
                    return false;
                });
        assertEquals(1, calls[0]);
    }

    private File recording(int seconds, int pauseAt) throws IOException {
        File file = folder.newFile();
        try (WavFile.Writer writer = new WavFile.Writer(file)) {
            for (int second = 0; second < seconds; second++) {
                short[] samples = new short[RATE];
                for (int i = 0; i < RATE; i++) {
                    boolean pause = second == pauseAt && i < RATE / 2;
                    samples[i] = pause ? 0 : (short) (8000 * Math.sin(i * 0.1));
                }
                writer.write(samples, 0, RATE);
            }
        }
        return file;
    }
}
