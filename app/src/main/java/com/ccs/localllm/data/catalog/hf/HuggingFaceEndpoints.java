package com.ccs.localllm.data.catalog.hf;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;

/** Builds Hugging Face Hub URLs. Knows nothing about HTTP or parsing. */
final class HuggingFaceEndpoints {

    private static final String HOST = "https://huggingface.co";
    private static final String API = HOST + "/api";
    private static final String DEFAULT_REVISION = "main";
    private static final String UTF_8 = "UTF-8";

    private HuggingFaceEndpoints() {
    }

    /**
     * Repositories matching {@code query}, most downloaded first.
     *
     * @param ggufOnly restricts the result to repositories carrying the {@code gguf} tag.
     *                 Not every repository that publishes GGUF weights is tagged, so callers
     *                 fall back to an unfiltered search when this yields nothing.
     */
    static String search(String query, int limit, boolean ggufOnly) {
        return API + "/models?search=" + encode(query)
                + (ggufOnly ? "&filter=gguf" : "")
                + "&sort=downloads&direction=-1"
                + "&limit=" + limit;
    }

    /** GGUF repositories of one account, most downloaded first. */
    static String publishedBy(String author, String query, int limit) {
        return API + "/models?author=" + encode(author)
                + (query.isEmpty() ? "" : "&search=" + encode(query))
                + "&filter=gguf&sort=downloads&direction=-1"
                + "&limit=" + limit;
    }

    /** Flat listing of every file in the repository, including byte sizes. */
    static String tree(String repositoryId) {
        return API + "/models/" + repositoryId + "/tree/" + DEFAULT_REVISION + "?recursive=true";
    }

    static String modelCard(String repositoryId) {
        return HOST + "/" + repositoryId + "/raw/" + DEFAULT_REVISION + "/README.md";
    }

    static String resolve(String repositoryId, String pathInRepository) {
        return HOST + "/" + repositoryId + "/resolve/" + DEFAULT_REVISION + "/"
                + encodePath(pathInRepository) + "?download=true";
    }

    private static String encodePath(String path) {
        StringBuilder encoded = new StringBuilder();
        for (String segment : path.split("/")) {
            if (encoded.length() > 0) {
                encoded.append('/');
            }
            encoded.append(encode(segment));
        }
        return encoded.toString();
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, UTF_8).replace("+", "%20");
        } catch (UnsupportedEncodingException impossible) {
            throw new AssertionError(UTF_8 + " is always available", impossible);
        }
    }
}
