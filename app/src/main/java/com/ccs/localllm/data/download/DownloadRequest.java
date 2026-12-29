package com.ccs.localllm.data.download;

import com.ccs.localllm.model.LocalFileNames;
import com.ccs.localllm.model.ModelFile;

/** Everything needed to fetch one weight file and name it locally. */
public final class DownloadRequest {

    private final String url;
    private final String localFileName;
    private final long expectedSizeBytes;
    private final DownloadRequest projector;

    private DownloadRequest(String url, String localFileName, long expectedSizeBytes,
                            DownloadRequest projector) {
        this.url = url;
        this.localFileName = localFileName;
        this.expectedSizeBytes = expectedSizeBytes;
        this.projector = projector;
    }

    public static DownloadRequest of(String repositoryId, ModelFile file, String url) {
        return new DownloadRequest(
                url,
                LocalFileNames.forRepositoryFile(repositoryId, file.path()),
                file.sizeBytes(),
                null);
    }

    /** The same model together with the projector it needs for photos and audio. */
    public DownloadRequest withProjector(DownloadRequest projector) {
        return new DownloadRequest(url, localFileName, expectedSizeBytes, projector);
    }

    /** {@code null} when the model only takes text. */
    public DownloadRequest projector() {
        return projector;
    }

    public String url() {
        return url;
    }

    public String localFileName() {
        return localFileName;
    }

    public long expectedSizeBytes() {
        return expectedSizeBytes;
    }
}
