package com.ccs.localllm.model;

/** Snapshot of an in-flight model download. */
public final class DownloadProgress {

    private static final int UNKNOWN_PERCENT = -1;

    private final long downloadedBytes;
    private final long totalBytes;
    private final double bytesPerSecond;

    public DownloadProgress(long downloadedBytes, long totalBytes, double bytesPerSecond) {
        this.downloadedBytes = downloadedBytes;
        this.totalBytes = totalBytes;
        this.bytesPerSecond = bytesPerSecond;
    }

    public long downloadedBytes() {
        return downloadedBytes;
    }

    public long totalBytes() {
        return totalBytes;
    }

    public double bytesPerSecond() {
        return bytesPerSecond;
    }

    public boolean hasKnownTotal() {
        return totalBytes > 0;
    }

    /** Completion in percent, or {@code -1} when the server did not report a size. */
    public int percent() {
        if (!hasKnownTotal()) {
            return UNKNOWN_PERCENT;
        }
        return (int) Math.min(100L, downloadedBytes * 100L / totalBytes);
    }
}
