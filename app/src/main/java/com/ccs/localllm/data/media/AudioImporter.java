package com.ccs.localllm.data.media;

import android.content.ContentResolver;
import android.content.res.AssetFileDescriptor;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;

import com.ccs.localllm.model.Attachment;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Decodes a recording of any format Android supports (M4A, OGG, MP3, a video's sound track…)
 * into the WAV the engine reads.
 */
public final class AudioImporter {

    /** Transcribing takes about as long as listening on a mid-range phone. */
    public static final int MAX_MINUTES = 30;

    private static final long MAX_SAMPLES = MAX_MINUTES * 60L * WavFile.SAMPLE_RATE;
    private static final long TIMEOUT_US = 10_000L;

    private final ContentResolver resolver;
    private final AttachmentStore store;

    public AudioImporter(ContentResolver resolver, AttachmentStore store) {
        this.resolver = resolver;
        this.store = store;
    }

    public Attachment importFrom(Uri source) throws MediaImportException {
        Attachment attachment = store.create(Attachment.Type.AUDIO);
        MediaExtractor extractor = new MediaExtractor();
        try (AssetFileDescriptor file = resolver.openAssetFileDescriptor(source, "r")) {
            if (file == null) {
                throw new IOException("Cannot open the recording");
            }
            extractor.setDataSource(file);
            long samples;
            try (WavFile.Writer writer = new WavFile.Writer(attachment.file())) {
                decode(extractor, selectAudioTrack(extractor), writer);
                samples = writer.samples();
            }
            if (samples == 0) {
                throw new IOException("The recording is empty");
            }
            return attachment;
        } catch (MediaImportException tooLong) {
            store.delete(attachment);
            throw tooLong;
        } catch (IOException | RuntimeException unreadable) {
            store.delete(attachment);
            throw new MediaImportException(MediaImportException.Reason.UNREADABLE, unreadable);
        } finally {
            extractor.release();
        }
    }

    private static MediaFormat selectAudioTrack(MediaExtractor extractor) throws IOException {
        for (int track = 0; track < extractor.getTrackCount(); track++) {
            MediaFormat format = extractor.getTrackFormat(track);
            String mime = format.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("audio/")) {
                extractor.selectTrack(track);
                return format;
            }
        }
        throw new IOException("No audio track");
    }

    private static void decode(MediaExtractor extractor, MediaFormat format, WavFile.Writer writer)
            throws IOException {
        MediaCodec codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
        try {
            codec.configure(format, null, null, 0);
            codec.start();
            pump(extractor, codec, writer);
        } finally {
            codec.release();
        }
    }

    private static void pump(MediaExtractor extractor, MediaCodec codec, WavFile.Writer writer)
            throws IOException {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        PcmResampler resampler = null;
        boolean floatSamples = false;
        boolean inputDone = false;
        while (true) {
            if (!inputDone) {
                inputDone = feedInput(extractor, codec);
            }
            int index = codec.dequeueOutputBuffer(info, TIMEOUT_US);
            if (index < 0) {
                continue;
            }
            if (info.size > 0) {
                if (resampler == null) {
                    // Known for certain only now: AAC may double the rate its header declares.
                    MediaFormat output = codec.getOutputFormat(index);
                    floatSamples = output.getInteger(MediaFormat.KEY_PCM_ENCODING,
                            AudioFormat.ENCODING_PCM_16BIT) == AudioFormat.ENCODING_PCM_FLOAT;
                    resampler = new PcmResampler(output.getInteger(MediaFormat.KEY_SAMPLE_RATE),
                            output.getInteger(MediaFormat.KEY_CHANNEL_COUNT), writer::write);
                }
                short[] samples = samplesOf(codec.getOutputBuffer(index), info, floatSamples);
                resampler.feed(samples, samples.length);
            }
            codec.releaseOutputBuffer(index, false);
            if (writer.samples() > MAX_SAMPLES) {
                throw new MediaImportException(MediaImportException.Reason.TOO_LONG, null);
            }
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                if (resampler != null) {
                    resampler.finish();
                }
                return;
            }
        }
    }

    /** @return true once the end of the file has been passed on. */
    private static boolean feedInput(MediaExtractor extractor, MediaCodec codec) {
        int index = codec.dequeueInputBuffer(TIMEOUT_US);
        if (index < 0) {
            return false;
        }
        int size = extractor.readSampleData(codec.getInputBuffer(index), 0);
        if (size < 0) {
            codec.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
            return true;
        }
        codec.queueInputBuffer(index, 0, size, extractor.getSampleTime(), 0);
        extractor.advance();
        return false;
    }

    private static short[] samplesOf(ByteBuffer buffer, MediaCodec.BufferInfo info,
                                     boolean floatSamples) {
        buffer.position(info.offset).limit(info.offset + info.size);
        ByteBuffer data = buffer.slice().order(ByteOrder.nativeOrder());
        if (!floatSamples) {
            short[] samples = new short[info.size / 2];
            data.asShortBuffer().get(samples);
            return samples;
        }
        short[] samples = new short[info.size / 4];
        for (int i = 0; i < samples.length; i++) {
            float value = Math.max(-1f, Math.min(1f, data.getFloat(i * 4)));
            samples[i] = (short) (value * Short.MAX_VALUE);
        }
        return samples;
    }
}
