package com.ccs.localllm.data.chat;

import android.content.ContentValues;
import android.content.Context;

import com.ccs.localllm.core.Texts;
import com.ccs.localllm.data.media.AttachmentStore;
import com.ccs.localllm.model.AssistantAnswer;
import com.ccs.localllm.model.Attachment;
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
    private final AttachmentStore attachments;

    public ChatRepository(Context context, AttachmentStore attachments) {
        ChatDatabase database = new ChatDatabase(context.getApplicationContext());
        this.sessions = new SessionDao(database);
        this.messages = new MessageDao(database, attachments);
        this.attachments = attachments;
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
     * Appends a message and keeps the session summary in sync: the first message with any
     * text also becomes the session title, so the history drawer reads like the conversation.
     * For a lone photo that is the answer, which usually is the text of the photo.
     *
     * @param attachment {@code null} for plain text.
     */
    public ChatMessage appendMessage(long sessionId, MessageRole role, String content,
                                     Attachment attachment) {
        boolean namesSession = !titleText(role, content).isEmpty() && !hasText(sessionId);
        long now = System.currentTimeMillis();
        long id = messages.insert(sessionId, role, content, attachment, now);

        ContentValues summary = new ContentValues();
        summary.put(ChatContract.Sessions.UPDATED_AT, now);
        if (namesSession) {
            summary.put(ChatContract.Sessions.TITLE, titleText(role, content));
        }
        sessions.update(sessionId, summary);

        return new ChatMessage(id, sessionId, role, content, attachment, now);
    }

    public void deleteSession(long sessionId) {
        for (ChatMessage message : messages.selectBySession(sessionId)) {
            if (message.attachment() != null) {
                attachments.delete(message.attachment());
            }
        }
        sessions.delete(sessionId);
    }

    /** Drops sessions the user opened but never wrote in, and drafts never sent. */
    public void purgeEmptySessions() {
        sessions.deleteEmptySessions();
        attachments.deleteUnreferenced(messages.attachmentNames());
    }

    private boolean hasText(long sessionId) {
        for (ChatMessage message : messages.selectBySession(sessionId)) {
            if (!titleText(message.role(), message.content()).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private String titleText(MessageRole role, String content) {
        String text = role == MessageRole.ASSISTANT
                ? AssistantAnswer.of(content).answer() : content;
        return Texts.ellipsize(Texts.singleLine(text), TITLE_MAX_LENGTH);
    }
}
