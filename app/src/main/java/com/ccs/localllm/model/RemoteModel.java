package com.ccs.localllm.model;

import com.ccs.localllm.core.Texts;

/** A Hugging Face repository as it appears in search results. */
public final class RemoteModel {

    private final String repositoryId;
    private final String author;
    private final String name;
    private final long downloads;
    private final long likes;
    private final String lastModified;

    public RemoteModel(String repositoryId, String author, String name,
                       long downloads, long likes, String lastModified) {
        this.repositoryId = repositoryId;
        this.author = author;
        this.name = name;
        this.downloads = downloads;
        this.likes = likes;
        this.lastModified = lastModified;
    }

    /** Builds a model from the {@code author/name} identifier used by Hugging Face. */
    public static RemoteModel of(String repositoryId, long downloads, long likes, String lastModified) {
        int separator = repositoryId.indexOf('/');
        String author = separator > 0 ? repositoryId.substring(0, separator) : "";
        String name = separator > 0 ? repositoryId.substring(separator + 1) : repositoryId;
        return new RemoteModel(repositoryId, author, name, downloads, likes, lastModified);
    }

    public String repositoryId() {
        return repositoryId;
    }

    public String author() {
        return author;
    }

    public String name() {
        return name;
    }

    public long downloads() {
        return downloads;
    }

    public long likes() {
        return likes;
    }

    public String lastModified() {
        return lastModified;
    }

    public boolean hasAuthor() {
        return !Texts.isBlank(author);
    }
}
