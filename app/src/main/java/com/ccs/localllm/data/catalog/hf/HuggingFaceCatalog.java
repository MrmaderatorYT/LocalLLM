package com.ccs.localllm.data.catalog.hf;

import com.ccs.localllm.data.catalog.ModelCatalog;
import com.ccs.localllm.data.net.HttpStatusException;
import com.ccs.localllm.data.net.TextFetcher;
import com.ccs.localllm.model.MediaFilter;
import com.ccs.localllm.model.ModelQuery;
import com.ccs.localllm.model.RemoteModel;
import com.ccs.localllm.model.RemoteModelDetails;

import org.json.JSONException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** {@link ModelCatalog} backed by the public Hugging Face Hub API. */
public final class HuggingFaceCatalog implements ModelCatalog {

    private static final int SEARCH_LIMIT = 40;
    private static final int MERGED_LIMIT = 60;
    /** Large enough to cover everything the publisher has, so nothing is cut off by rank. */
    private static final int PUBLISHER_LIMIT = 500;
    private static final String DEFAULT_QUERY = "gguf";

    private final TextFetcher fetcher;
    private final HuggingFaceJsonMapper mapper;
    private final ModelCardReader cardReader;

    public HuggingFaceCatalog(TextFetcher fetcher) {
        this(fetcher, new HuggingFaceJsonMapper(), new ModelCardReader());
    }

    HuggingFaceCatalog(TextFetcher fetcher, HuggingFaceJsonMapper mapper, ModelCardReader cardReader) {
        this.fetcher = fetcher;
        this.mapper = mapper;
        this.cardReader = cardReader;
    }

    /**
     * Tagged repositories first; when the tag filter finds nothing the same query is
     * repeated without it, because plenty of repositories ship GGUF weights without ever
     * carrying the {@code gguf} tag. Whether such a repository really contains usable
     * weights is answered by {@link #details(RemoteModel)}.
     */
    @Override
    public List<RemoteModel> search(ModelQuery query) throws IOException {
        if (query.media() != MediaFilter.ANY) {
            return searchMediaModels(query);
        }
        List<RemoteModel> tagged = runSearch(query, true);
        return tagged.isEmpty() ? runSearch(query, false) : tagged;
    }

    @Override
    public RemoteModelDetails details(RemoteModel model) throws IOException {
        String listing = fetcher.fetch(HuggingFaceEndpoints.tree(model.repositoryId()));
        String description = fetchDescription(model.repositoryId());
        try {
            return new RemoteModelDetails(model, description,
                    mapper.toGgufFiles(listing), mapper.toProjector(listing));
        } catch (JSONException malformed) {
            throw new IOException("Unexpected file listing for " + model.repositoryId(), malformed);
        }
    }

    @Override
    public String downloadUrl(String repositoryId, String pathInRepository) {
        return HuggingFaceEndpoints.resolve(repositoryId, pathInRepository);
    }

    private List<RemoteModel> searchMediaModels(ModelQuery query) throws IOException {
        List<RemoteModel> matching = new ArrayList<>();
        for (RemoteModel model : fetchModels(HuggingFaceEndpoints.publishedBy(
                MediaModelNaming.PUBLISHER, query.text(), PUBLISHER_LIMIT))) {
            if (MediaModelNaming.matches(model.name(), query.media())) {
                matching.add(model);
            }
        }
        return matching;
    }

    private List<RemoteModel> runSearch(ModelQuery query, boolean ggufOnly) throws IOException {
        if (!query.uncensoredOnly()) {
            return fetchModels(query.hasText() ? query.text() : DEFAULT_QUERY, ggufOnly);
        }
        return searchAllUncensoredTerms(query, ggufOnly);
    }

    /**
     * One request per naming variant, merged and de-duplicated by repository id. Ordering
     * follows download count so the terms do not compete for the top of the list.
     */
    private List<RemoteModel> searchAllUncensoredTerms(ModelQuery query, boolean ggufOnly)
            throws IOException {
        Map<String, RemoteModel> merged = new LinkedHashMap<>();
        for (String term : UncensoredNaming.TERMS) {
            for (RemoteModel model : fetchModels(combine(query.text(), term), ggufOnly)) {
                merged.putIfAbsent(model.repositoryId(), model);
            }
        }
        List<RemoteModel> results = new ArrayList<>(merged.values());
        Collections.sort(results, Comparator.comparingLong(RemoteModel::downloads).reversed());
        return results.size() > MERGED_LIMIT ? results.subList(0, MERGED_LIMIT) : results;
    }

    private String combine(String text, String term) {
        return text.isEmpty() ? term : text + " " + term;
    }

    private List<RemoteModel> fetchModels(String query, boolean ggufOnly) throws IOException {
        return fetchModels(HuggingFaceEndpoints.search(query, SEARCH_LIMIT, ggufOnly));
    }

    private List<RemoteModel> fetchModels(String url) throws IOException {
        String json = fetcher.fetch(url);
        try {
            return mapper.toModels(json);
        } catch (JSONException malformed) {
            throw new IOException("Unexpected search response", malformed);
        }
    }

    /** A missing model card is normal and must not fail the whole details request. */
    private String fetchDescription(String repositoryId) throws IOException {
        try {
            return cardReader.toDescription(fetcher.fetch(HuggingFaceEndpoints.modelCard(repositoryId)));
        } catch (HttpStatusException absent) {
            if (absent.isNotFound()) {
                return "";
            }
            throw absent;
        }
    }
}
