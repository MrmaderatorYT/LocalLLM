package com.ccs.localllm.data.chat;

import android.content.ContentValues;
import android.content.Context;

import com.ccs.localllm.core.Texts;
import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.model.ChatSession;
import com.ccs.localllm.model.MessageRole;

import java.util.List;

/**
 * Single entry point to chat history. Every method blocks, so callers must run it
 * on a background executor.
 */
public final class ChatRepository {

    private static final int TITLE_MAX_LENGTH = 48;

    private final SessionDao sessions;
    private final MessageDao messages;

    public ChatRepository(Context context) {
        ChatDatabase database = new ChatDatabase(context.getApplicationContext());
        this.sessions = new SessionDao(database);
        this.messages = new MessageDao(database);
    }

    public ChatSession createSession(String fallbackTitle, String modelName) {
        long now = System.currentTimeMillis();
        long id = sessions.insert(fallbackTitle, Texts.orEmpty(modelName), now);
        return new ChatSession(id, fallbackTitle, Texts.orEmpty(modelName), now, now, 0);
    }

    public List<ChatSession> allSessions() {
        return sessions.selectAll();
    }

    /** @return the stored session, or {@code null} when it was deleted meanwhile. */
    public ChatSession findSession(long sessionId) {
        return sessions.selectById(sessionId);
    }

    public List<ChatMessage> messagesOf(long sessionId) {
        return messages.selectBySession(sessionId);
    }

    /**
     * Appends a message and keeps the session summary in sync: the first user message
     * also becomes the session title, so the history drawer reads like the conversation.
     */
    public ChatMessage appendMessage(long sessionId, MessageRole role, String content) {
        boolean firstMessage = messages.countBySession(sessionId) == 0;
        long now = System.currentTimeMillis();
        long id = messages.insert(sessionId, role, content, now);

        ContentValues summary = new ContentValues();
        summary.put(ChatContract.Sessions.UPDATED_AT, now);
        if (firstMessage && role == MessageRole.USER) {
            summary.put(ChatContract.Sessions.TITLE, toTitle(content));
        }
        sessions.update(sessionId, summary);

        return new ChatMessage(id, sessionId, role, content, now);
    }

    public void deleteSession(long sessionId) {
        sessions.delete(sessionId);
    }

    /** Drops sessions the user opened but never wrote in, so history stays clean. */
    public void purgeEmptySessions() {
        sessions.deleteEmptySessions();
    }

    private String toTitle(String content) {
        return Texts.ellipsize(Texts.singleLine(content), TITLE_MAX_LENGTH);
    }
}
