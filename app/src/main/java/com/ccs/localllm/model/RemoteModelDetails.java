package com.ccs.localllm.model;

import java.util.Collections;
import java.util.List;

/** Everything the details screen needs about one Hugging Face repository. */
public final class RemoteModelDetails {

    private final RemoteModel model;
    private final String description;
    private final List<ModelFile> files;

    public RemoteModelDetails(RemoteModel model, String description, List<ModelFile> files) {
        this.model = model;
        this.description = description;
        this.files = Collections.unmodifiableList(files);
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

    public boolean hasFiles() {
        return !files.isEmpty();
    }
}
