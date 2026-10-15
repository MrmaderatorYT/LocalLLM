package com.ccs.localllm.data.net;

import java.io.IOException;

/** Reads a textual resource (JSON, Markdown) over HTTP. */
public interface TextFetcher {

    String fetch(String url) throws IOException;
}
