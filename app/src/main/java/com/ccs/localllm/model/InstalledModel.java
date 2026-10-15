package com.ccs.localllm.model;

import java.io.File;

/** A GGUF model that finished downloading and lives in app storage. */
public final class InstalledModel {

    private final File file;

    public InstalledModel(File file) {
        this.file = file;
    }

    public File file() {
        return file;
    }

    public String fileName() {
        return file.getName();
    }

    public long sizeBytes() {
        return file.length();
    }

    public long installedAt() {
        return file.lastModified();
    }

    /** Human-facing title, without the origin prefix and the {@code .gguf} suffix. */
    public String displayName() {
        return LocalFileNames.modelTitle(fileName());
    }

    /** Hugging Face repository the weights came from, or an empty string. */
    public String origin() {
        return LocalFileNames.origin(fileName());
    }
}
