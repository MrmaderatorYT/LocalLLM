package com.ccs.localllm.data.download;

import com.ccs.localllm.model.LocalFileNames;
import com.ccs.localllm.model.ModelFile;

/** Everything needed to fetch one weight file and name it locally. */
public final class DownloadRequest {

    private final String url;
    private final String localFileName;
    private final long expectedSizeBytes;

    public DownloadRequest(String url, String localFileName, long expectedSizeBytes) {
        this.url = url;
        this.localFileName = localFileName;
        this.expectedSizeBytes = expectedSizeBytes;
    }

    public static DownloadRequest of(String repositoryId, ModelFile file, String url) {
        return new DownloadRequest(
                url,
                LocalFileNames.forRepositoryFile(repositoryId, file.path()),
                file.sizeBytes());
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
