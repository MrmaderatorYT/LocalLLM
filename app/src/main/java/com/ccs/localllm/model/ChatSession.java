package com.ccs.localllm.model;

/** A saved conversation shown in the history drawer. */
public final class ChatSession {

    public static final long NO_ID = -1L;

    private final long id;
    private final String title;
    private final String modelName;
    private final long createdAt;
    private final long updatedAt;
    private final int messageCount;

    public ChatSession(long id, String title, String modelName,
                       long createdAt, long updatedAt, int messageCount) {
        this.id = id;
        this.title = title;
        this.modelName = modelName;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.messageCount = messageCount;
    }

    public long id() {
        return id;
    }

    public String title() {
        return title;
    }

    public String modelName() {
        return modelName;
    }

    public long createdAt() {
        return createdAt;
    }

    public long updatedAt() {
        return updatedAt;
    }

    public int messageCount() {
        return messageCount;
    }

    public boolean isEmpty() {
        return messageCount == 0;
    }
}
