package com.ccs.localllm.data.catalog;

import com.ccs.localllm.model.ModelQuery;
import com.ccs.localllm.model.RemoteModel;
import com.ccs.localllm.model.RemoteModelDetails;

import java.io.IOException;
import java.util.List;

/**
 * Source of downloadable models. Implementations block, so callers must stay off
 * the main thread.
 */
public interface ModelCatalog {

    List<RemoteModel> search(ModelQuery query) throws IOException;

    RemoteModelDetails details(RemoteModel model) throws IOException;

    /** Absolute URL of a weight file inside the given repository. */
    String downloadUrl(String repositoryId, String pathInRepository);
}
