package com.ccs.localllm.llm;

import com.ccs.localllm.model.GgufNaming;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Looks at a downloaded file before blaming the runtime.
 *
 * <p>llama.cpp answers a failed load with a bare error code, which tells the user nothing.
 * Reading the first few bytes separates the cases that actually happen: an LFS pointer
 * served instead of the weights, a truncated download, or a perfectly valid GGUF file that
 * simply is not a standalone model.
 */
public final class ModelFileDiagnostics {

    private static final byte[] GGUF_MAGIC = {'G', 'G', 'U', 'F'};
    private static final String LFS_POINTER_PREFIX = "version https://git-lfs";
    private static final int PROBE_BYTES = 64;

    /** @return why this file cannot be loaded, or {@code null} when it looks sound. */
    public ModelLoadFailure diagnose(File file) {
        if (!file.isFile()) {
            return ModelLoadFailure.FILE_MISSING;
        }
        if (file.length() == 0) {
            return ModelLoadFailure.FILE_EMPTY;
        }
        byte[] head = readHead(file);
        if (head == null || head.length < GGUF_MAGIC.length) {
            return ModelLoadFailure.NOT_GGUF;
        }
        if (isLfsPointer(head)) {
            return ModelLoadFailure.LFS_POINTER;
        }
        if (!startsWithMagic(head)) {
            return ModelLoadFailure.NOT_GGUF;
        }
        if (!GgufNaming.isStandaloneModel(file.getName())) {
            return ModelLoadFailure.NOT_A_STANDALONE_MODEL;
        }
        return null;
    }

    private byte[] readHead(File file) {
        try (DataInputStream input = new DataInputStream(new FileInputStream(file))) {
            byte[] head = new byte[(int) Math.min(PROBE_BYTES, file.length())];
            input.readFully(head);
            return head;
        } catch (IOException unreadable) {
            return null;
        }
    }

    private boolean startsWithMagic(byte[] head) {
        for (int i = 0; i < GGUF_MAGIC.length; i++) {
            if (head[i] != GGUF_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    private boolean isLfsPointer(byte[] head) {
        return new String(head, StandardCharsets.US_ASCII).startsWith(LFS_POINTER_PREFIX);
    }
}
