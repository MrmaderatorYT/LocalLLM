package com.ccs.localllm.data.catalog.hf;

import com.ccs.localllm.model.GgufNaming;
import com.ccs.localllm.model.LocalFileNames;
import com.ccs.localllm.model.ModelFile;
import com.ccs.localllm.model.RemoteModel;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/** Translates Hub JSON payloads into domain objects. */
final class HuggingFaceJsonMapper {

    private static final String FIELD_ID = "id";
    private static final String FIELD_DOWNLOADS = "downloads";
    private static final String FIELD_LIKES = "likes";
    private static final String FIELD_LAST_MODIFIED = "lastModified";
    private static final String FIELD_TYPE = "type";
    private static final String FIELD_PATH = "path";
    private static final String FIELD_SIZE = "size";
    private static final String TYPE_FILE = "file";

    List<RemoteModel> toModels(String json) throws JSONException {
        JSONArray array = new JSONArray(json);
        List<RemoteModel> models = new ArrayList<>(array.length());
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null) {
                continue;
            }
            String repositoryId = item.optString(FIELD_ID, "");
            if (repositoryId.isEmpty()) {
                continue;
            }
            models.add(RemoteModel.of(
                    repositoryId,
                    item.optLong(FIELD_DOWNLOADS, 0L),
                    item.optLong(FIELD_LIKES, 0L),
                    item.optString(FIELD_LAST_MODIFIED, "")));
        }
        return models;
    }

    /**
     * Loadable GGUF models only, smallest first, so the cheapest option is the obvious one.
     * Projectors, draft heads and shards are dropped — see {@link GgufNaming} for why they
     * cannot be used on their own.
     */
    List<ModelFile> toGgufFiles(String json) throws JSONException {
        List<ModelFile> files = filesMatching(json, GgufNaming::isStandaloneModel);
        Collections.sort(files, Comparator.comparingLong(ModelFile::sizeBytes));
        return files;
    }

    /** The projector to pair with every model of the repository, or {@code null}. */
    ModelFile toProjector(String json) throws JSONException {
        List<ModelFile> projectors = filesMatching(json,
                path -> LocalFileNames.isGguf(path) && GgufNaming.isProjector(path));
        return projectors.isEmpty() ? null : Collections.min(projectors,
                Comparator.comparingInt(GgufNaming::projectorRank)
                        .thenComparingLong(ModelFile::sizeBytes));
    }

    private static List<ModelFile> filesMatching(String json, Predicate<String> filter)
            throws JSONException {
        JSONArray array = new JSONArray(json);
        List<ModelFile> files = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject item = array.optJSONObject(i);
            if (item == null || !TYPE_FILE.equals(item.optString(FIELD_TYPE))) {
                continue;
            }
            String path = item.optString(FIELD_PATH, "");
            if (filter.test(path)) {
                files.add(new ModelFile(path, item.optLong(FIELD_SIZE, 0L)));
            }
        }
        return files;
    }
}
