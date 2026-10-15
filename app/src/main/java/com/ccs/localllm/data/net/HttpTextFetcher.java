package com.ccs.localllm.data.net;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;

/** {@link TextFetcher} on top of {@link HttpURLConnection}, capped to a sane body size. */
public final class HttpTextFetcher implements TextFetcher {

    private static final int BUFFER_SIZE = 8 * 1024;
    private static final int MAX_BODY_BYTES = 512 * 1024;

    private final HttpConnections connections;

    public HttpTextFetcher(HttpConnections connections) {
        this.connections = connections;
    }

    @Override
    public String fetch(String url) throws IOException {
        HttpURLConnection connection = connections.open(url);
        try {
            int status = connection.getResponseCode();
            if (status < HttpURLConnection.HTTP_OK || status >= HttpURLConnection.HTTP_MULT_CHOICE) {
                throw new HttpStatusException(status, connection.getResponseMessage());
            }
            return readBody(connection);
        } finally {
            connection.disconnect();
        }
    }

    private String readBody(HttpURLConnection connection) throws IOException {
        try (InputStream input = connection.getInputStream()) {
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            byte[] buffer = new byte[BUFFER_SIZE];
            int read;
            while ((read = input.read(buffer)) != -1 && body.size() < MAX_BODY_BYTES) {
                body.write(buffer, 0, read);
            }
            return new String(body.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
