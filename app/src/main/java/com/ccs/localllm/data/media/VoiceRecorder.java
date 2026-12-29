package com.ccs.localllm.data.media;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;

import com.ccs.localllm.core.AppExecutors;
import com.ccs.localllm.model.Attachment;

import java.io.IOException;

/** Records the microphone into an {@link Attachment}. The caller holds the permission. */
public final class VoiceRecorder {

    public enum Mode {

        /** Until {@link Session#finish()}. */
        MANUAL,

        /** Until the speaker pauses; for a hands-free conversation. */
        ONE_PHRASE
    }

    /** All callbacks are delivered on the main thread. */
    public interface Listener {

        default void onElapsed(long millis) {
        }

        void onRecorded(Attachment recording);

        /** Nothing was said, or the recording was too short to contain a word. */
        void onNothingRecorded();

        void onFailed(Throwable error);
    }

    private static final int CHUNK_SAMPLES = WavFile.SAMPLE_RATE / 10;
    private static final long MIN_SAMPLES = WavFile.SAMPLE_RATE / 2;
    private static final long MAX_SAMPLES = AudioImporter.MAX_MINUTES * 60L * WavFile.SAMPLE_RATE;

    private final AppExecutors executors;
    private final AttachmentStore store;

    public VoiceRecorder(AppExecutors executors, AttachmentStore store) {
        this.executors = executors;
        this.store = store;
    }

    public Session start(Mode mode, Listener listener) {
        Session session = new Session(mode, listener);
        new Thread(session::run, "voice-recorder").start();
        return session;
    }

    /** One recording in progress. */
    public final class Session {

        private final Mode mode;
        private final Listener listener;

        private volatile boolean finished;
        private volatile boolean cancelled;

        private Session(Mode mode, Listener listener) {
            this.mode = mode;
            this.listener = listener;
        }

        /** Keeps what has been recorded so far. */
        public void finish() {
            finished = true;
        }

        /** Discards the recording; the listener is not called any more. */
        public void cancel() {
            cancelled = true;
        }

        private void run() {
            Attachment recording = store.create(Attachment.Type.AUDIO);
            boolean keep = false;
            try {
                keep = record(recording);
                boolean recorded = keep;
                deliver(() -> {
                    if (recorded) {
                        listener.onRecorded(recording);
                    } else {
                        listener.onNothingRecorded();
                    }
                });
            } catch (IOException | RuntimeException error) {
                keep = false;
                deliver(() -> listener.onFailed(error));
            } finally {
                if (!keep || cancelled) {
                    store.delete(recording);
                }
            }
        }

        private boolean record(Attachment recording) throws IOException {
            AudioRecord microphone = openMicrophone();
            try (WavFile.Writer writer = new WavFile.Writer(recording.file())) {
                microphone.startRecording();
                SpeechDetector detector = new SpeechDetector();
                short[] chunk = new short[CHUNK_SAMPLES];
                while (!finished && !cancelled && writer.samples() < MAX_SAMPLES) {
                    int count = microphone.read(chunk, 0, chunk.length);
                    if (count < 0) {
                        throw new IOException("Microphone error " + count);
                    }
                    writer.write(chunk, 0, count);
                    long elapsed = writer.samples() * 1000 / WavFile.SAMPLE_RATE;
                    deliver(() -> listener.onElapsed(elapsed));
                    if (mode == Mode.ONE_PHRASE) {
                        detector.feed(chunk, count);
                        if (detector.isPhraseOver()) {
                            return true;
                        }
                        if (detector.isSilent()) {
                            return false;
                        }
                    }
                }
                return writer.samples() >= MIN_SAMPLES
                        && (mode == Mode.MANUAL || detector.hasSpeech());
            } finally {
                microphone.release();
            }
        }

        private void deliver(Runnable event) {
            executors.postToMain(() -> {
                if (!cancelled) {
                    event.run();
                }
            });
        }
    }

    @SuppressLint("MissingPermission")
    private static AudioRecord openMicrophone() throws IOException {
        int minimum = AudioRecord.getMinBufferSize(WavFile.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord microphone = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
                WavFile.SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                Math.max(minimum, 4 * CHUNK_SAMPLES * WavFile.BYTES_PER_SAMPLE));
        if (microphone.getState() != AudioRecord.STATE_INITIALIZED) {
            microphone.release();
            throw new IOException("The microphone is unavailable");
        }
        return microphone;
    }
}
