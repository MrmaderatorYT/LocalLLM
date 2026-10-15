package com.ccs.localllm.data.download;

import com.ccs.localllm.core.Cancellable;
import com.ccs.localllm.model.DownloadProgress;

import java.io.File;
import java.io.IOException;

/** Copies a remote file to local storage, reporting progress as it goes. */
public interface FileTransfer {

    /** Progress arrives on the calling thread; implementations throttle the rate. */
    interface Listener {
        void onProgress(DownloadProgress progress);
    }

    /**
     * @throws TransferCancelledException when {@code cancellable} was tripped mid-flight.
     */
    void transfer(String url, File destination, Listener listener, Cancellable cancellable)
            throws IOException;
}
