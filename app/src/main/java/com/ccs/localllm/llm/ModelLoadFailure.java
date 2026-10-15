package com.ccs.localllm.llm;

/**
 * Why a model could not be loaded. The native bridge only ever answers with a numeric code,
 * so the file itself is inspected to turn that into something a user can act on.
 */
public enum ModelLoadFailure {

    /** The file vanished — deleted from another screen, or storage was unmounted. */
    FILE_MISSING,

    /** Zero bytes on disk; the download never produced anything. */
    FILE_EMPTY,

    /** A Git LFS pointer instead of the weights, i.e. the server refused the real file. */
    LFS_POINTER,

    /** The GGUF magic number is absent: the download is truncated or is not a model. */
    NOT_GGUF,

    /** A vision projector or a shard — valid GGUF, but not loadable on its own. */
    NOT_A_STANDALONE_MODEL,

    /** Header is fine, yet llama.cpp refused: unknown architecture or not enough memory. */
    UNSUPPORTED_MODEL,

    /** Weights loaded but the inference context could not be created. */
    CONTEXT_FAILED,

    /** Anything else reported by the runtime. */
    RUNTIME_ERROR
}
