package com.ccs.localllm.data.download;

import com.ccs.localllm.core.Cancellable;
import com.ccs.localllm.data.net.HttpConnections;
import com.ccs.localllm.data.net.HttpStatusException;
import com.ccs.localllm.model.DownloadProgress;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Streams a file over HTTP with resume support: an interrupted download continues
 * from the bytes already on disk whenever the server honours {@code Range}.
 */
public final class HttpFileTransfer implements FileTransfer {

    private static final int BUFFER_SIZE = 64 * 1024;
    private static final long PROGRESS_INTERVAL_MS = 300L;
    private static final int HTTP_PARTIAL_CONTENT = 206;

    private final HttpConnections connections;

    public HttpFileTransfer(HttpConnections connections) {
        this.connections = connections;
    }

    @Override
    public void transfer(String url, File destination, Listener listener, Cancellable cancellable)
            throws IOException {
        long alreadyOnDisk = destination.length();
        HttpURLConnection connection = connections.open(url, rangeHeader(alreadyOnDisk));
        try {
            int status = connection.getResponseCode();
            boolean resuming = status == HTTP_PARTIAL_CONTENT;
            if (!resuming && status != HttpURLConnection.HTTP_OK) {
                throw new HttpStatusException(status, connection.getResponseMessage());
            }
            long offset = resuming ? alreadyOnDisk : 0L;
            long totalBytes = offset + Math.max(0L, connection.getContentLengthLong());
            copy(connection, destination, offset, totalBytes, listener, cancellable);
        } finally {
            connection.disconnect();
        }
    }

    private Map<String, String> rangeHeader(long alreadyOnDisk) {
        if (alreadyOnDisk <= 0) {
            return Collections.emptyMap();
        }
        Map<String, String> headers = new HashMap<>(1);
        headers.put("Range", "bytes=" + alreadyOnDisk + "-");
        return headers;
    }

    private void copy(HttpURLConnection connection, File destination, long offset, long totalBytes,
                      Listener listener, Cancellable cancellable) throws IOException {
        ProgressThrottle throttle = new ProgressThrottle(listener, offset, totalBytes);
        try (InputStream input = connection.getInputStream();
             OutputStream output = new BufferedOutputStream(
                     new FileOutputStream(destination, offset > 0), BUFFER_SIZE)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = input.read(buffer)) != -1) {
                if (cancellable.isCancelled()) {
                    output.flush();
                    throw new TransferCancelledException();
                }
                output.write(buffer, 0, read);
                throttle.advance(read);
            }
            output.flush();
        }
        throttle.publishFinal();
    }

    /** Keeps progress callbacks (and therefore UI work) down to a few per second. */
    private static final class ProgressThrottle {

        private final Listener listener;
        private final long totalBytes;

        private long downloaded;
        private long windowStartAt = System.currentTimeMillis();
        private long windowBytes;

        ProgressThrottle(Listener listener, long startingBytes, long totalBytes) {
            this.listener = listener;
            this.downloaded = startingBytes;
            this.totalBytes = totalBytes;
        }

        void advance(int bytes) {
            downloaded += bytes;
            windowBytes += bytes;
            long now = System.currentTimeMillis();
            long elapsed = now - windowStartAt;
            if (elapsed < PROGRESS_INTERVAL_MS) {
                return;
            }
            listener.onProgress(new DownloadProgress(downloaded, totalBytes,
                    windowBytes * 1000.0 / elapsed));
            windowStartAt = now;
            windowBytes = 0;
        }

        void publishFinal() {
            listener.onProgress(new DownloadProgress(downloaded, totalBytes, 0));
        }
    }
}
