package com.ccs.localllm.data.net;

import java.io.IOException;

/** Raised when a server answers with a non-successful status code. */
public final class HttpStatusException extends IOException {

    private static final int NOT_FOUND = 404;

    private final int statusCode;

    public HttpStatusException(int statusCode, String message) {
        super("HTTP " + statusCode + (message == null ? "" : " " + message));
        this.statusCode = statusCode;
    }

    public int statusCode() {
        return statusCode;
    }

    public boolean isNotFound() {
        return statusCode == NOT_FOUND;
    }
}
