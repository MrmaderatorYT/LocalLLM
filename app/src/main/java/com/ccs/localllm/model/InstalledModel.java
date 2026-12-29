package com.ccs.localllm.model;

import java.io.File;

/** A GGUF model that finished downloading and lives in app storage. */
public final class InstalledModel {

    private final File file;
    private final File projector;

    /** @param projector the model's image and audio encoder, or {@code null}. */
    public InstalledModel(File file, File projector) {
        this.file = file;
        this.projector = projector;
    }

    public File file() {
        return file;
    }

    /** {@code null} for a model that only takes text. */
    public File projector() {
        return projector;
    }

    public String fileName() {
        return file.getName();
    }

    /** Weights together with the projector. */
    public long sizeBytes() {
        return file.length() + (projector == null ? 0 : projector.length());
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
