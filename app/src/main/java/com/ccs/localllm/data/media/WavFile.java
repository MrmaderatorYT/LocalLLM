package com.ccs.localllm.data.media;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Mono 16-bit PCM, the one audio format this app stores and feeds to the engine. */
public final class WavFile {

    public static final int SAMPLE_RATE = 16_000;
    public static final int BYTES_PER_SAMPLE = 2;
    static final int HEADER_BYTES = 44;

    private WavFile() {
    }

    /** Length of a file written by {@link Writer}, from its size alone. */
    public static long durationMillis(File wav) {
        long samples = Math.max(0, wav.length() - HEADER_BYTES) / BYTES_PER_SAMPLE;
        return samples * 1000 / SAMPLE_RATE;
    }

    /** Appends samples as they arrive and fills in the header at the end. */
    public static final class Writer implements AutoCloseable {

        private final File file;
        private final OutputStream output;
        private long samples;

        public Writer(File file) throws IOException {
            this.file = file;
            this.output = new BufferedOutputStream(new FileOutputStream(file));
            output.write(new byte[HEADER_BYTES]);
        }

        public void write(short[] data, int offset, int count) throws IOException {
            byte[] bytes = new byte[count * BYTES_PER_SAMPLE];
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    .put(data, offset, count);
            output.write(bytes);
            samples += count;
        }

        public long samples() {
            return samples;
        }

        @Override
        public void close() throws IOException {
            output.close();
            try (RandomAccessFile header = new RandomAccessFile(file, "rw")) {
                header.write(header(samples * BYTES_PER_SAMPLE));
            }
        }

        private static byte[] header(long dataBytes) {
            ByteBuffer buffer = ByteBuffer.allocate(HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN);
            buffer.put(new byte[]{'R', 'I', 'F', 'F'}).putInt((int) (36 + dataBytes));
            buffer.put(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '}).putInt(16);
            buffer.putShort((short) 1).putShort((short) 1);
            buffer.putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * BYTES_PER_SAMPLE);
            buffer.putShort((short) BYTES_PER_SAMPLE).putShort((short) 16);
            buffer.put(new byte[]{'d', 'a', 't', 'a'}).putInt((int) dataBytes);
            return buffer.array();
        }
    }
}
