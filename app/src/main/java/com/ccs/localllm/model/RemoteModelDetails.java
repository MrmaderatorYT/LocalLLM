package com.ccs.localllm.model;

import java.util.Collections;
import java.util.List;

/** Everything the details screen needs about one Hugging Face repository. */
public final class RemoteModelDetails {

    private final RemoteModel model;
    private final String description;
    private final List<ModelFile> files;
    private final ModelFile projector;

    public RemoteModelDetails(RemoteModel model, String description, List<ModelFile> files,
                              ModelFile projector) {
        this.model = model;
        this.description = description;
        this.files = Collections.unmodifiableList(files);
        this.projector = projector;
    }

    public RemoteModel model() {
        return model;
    }

    /** Markdown description taken from the model card. */
    public String description() {
        return description;
    }

    public List<ModelFile> files() {
        return files;
    }

    /** The encoder that lets these models take photos or audio; {@code null} for text-only ones. */
    public ModelFile projector() {
        return projector;
    }

    public boolean hasFiles() {
        return !files.isEmpty();
    }
}
