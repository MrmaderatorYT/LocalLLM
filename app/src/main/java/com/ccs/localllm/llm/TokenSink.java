package com.ccs.localllm.llm;

/** Receives generated text piece by piece and can stop the loop early. */
public interface TokenSink {

    void onToken(String token);

    boolean isCancelled();
}
