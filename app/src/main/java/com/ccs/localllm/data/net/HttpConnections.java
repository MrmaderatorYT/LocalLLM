package com.ccs.localllm.data.net;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.Map;

/**
 * Opens HTTP connections and follows redirects across protocols, which
 * {@link HttpURLConnection} refuses to do on its own. Hugging Face always
 * redirects weight downloads to a CDN host, so this is required.
 */
public class HttpConnections {

    private static final int MAX_REDIRECTS = 5;
    private static final int CONNECT_TIMEOUT_MS = 20_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    private static final String USER_AGENT = "LocalLLM-Android/1.0 (+llama.cpp)";

    public HttpURLConnection open(String url) throws IOException {
        return open(url, Collections.emptyMap());
    }

    public HttpURLConnection open(String url, Map<String, String> headers) throws IOException {
        String target = url;
        for (int redirect = 0; redirect <= MAX_REDIRECTS; redirect++) {
            HttpURLConnection connection = connect(target, headers);
            String location = redirectLocation(connection);
            if (location == null) {
                return connection;
            }
            connection.disconnect();
            target = new URL(new URL(target), location).toString();
        }
        throw new IOException("Too many redirects for " + url);
    }

    private HttpURLConnection connect(String url, Map<String, String> headers) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
        connection.setReadTimeout(READ_TIMEOUT_MS);
        connection.setRequestProperty("User-Agent", USER_AGENT);
        // Identity encoding keeps Content-Length meaningful for progress reporting.
        connection.setRequestProperty("Accept-Encoding", "identity");
        for (Map.Entry<String, String> header : headers.entrySet()) {
            connection.setRequestProperty(header.getKey(), header.getValue());
        }
        connection.connect();
        return connection;
    }

    private String redirectLocation(HttpURLConnection connection) throws IOException {
        switch (connection.getResponseCode()) {
            case HttpURLConnection.HTTP_MOVED_PERM:
            case HttpURLConnection.HTTP_MOVED_TEMP:
            case HttpURLConnection.HTTP_SEE_OTHER:
            case 307:
            case 308:
                return connection.getHeaderField("Location");
            default:
                return null;
        }
    }
}
