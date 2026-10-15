package com.ccs.localllm.model;

/** One immutable turn of a conversation. */
public final class ChatMessage {

    public static final long NO_ID = -1L;

    private final long id;
    private final long sessionId;
    private final MessageRole role;
    private final String content;
    private final long createdAt;

    public ChatMessage(long id, long sessionId, MessageRole role, String content, long createdAt) {
        this.id = id;
        this.sessionId = sessionId;
        this.role = role;
        this.content = content;
        this.createdAt = createdAt;
    }

    public long id() {
        return id;
    }

    public long sessionId() {
        return sessionId;
    }

    public MessageRole role() {
        return role;
    }

    public String content() {
        return content;
    }

    public long createdAt() {
        return createdAt;
    }

    public ChatMessage withContent(String newContent) {
        return new ChatMessage(id, sessionId, role, newContent, createdAt);
    }
}
