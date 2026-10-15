package com.ccs.localllm.data.download;

import java.io.IOException;

/** Thrown when the caller cancelled a transfer; not an error condition. */
public final class TransferCancelledException extends IOException {

    public TransferCancelledException() {
        super("Transfer cancelled");
    }
}
