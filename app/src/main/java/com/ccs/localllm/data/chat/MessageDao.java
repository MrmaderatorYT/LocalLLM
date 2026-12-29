package com.ccs.localllm.data.chat;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteOpenHelper;

import com.ccs.localllm.data.media.AttachmentStore;
import com.ccs.localllm.model.Attachment;
import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.model.MessageRole;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads and writes rows of the {@code messages} table. */
final class MessageDao {

    private static final String[] COLUMNS = {
            ChatContract.Messages.ID,
            ChatContract.Messages.SESSION_ID,
            ChatContract.Messages.ROLE,
            ChatContract.Messages.CONTENT,
            ChatContract.Messages.ATTACHMENT,
            ChatContract.Messages.CREATED_AT
    };

    private final SQLiteOpenHelper helper;
    private final AttachmentStore attachments;

    MessageDao(SQLiteOpenHelper helper, AttachmentStore attachments) {
        this.helper = helper;
        this.attachments = attachments;
    }

    long insert(long sessionId, MessageRole role, String content, Attachment attachment, long now) {
        ContentValues values = new ContentValues();
        values.put(ChatContract.Messages.SESSION_ID, sessionId);
        values.put(ChatContract.Messages.ROLE, role.name());
        values.put(ChatContract.Messages.CONTENT, content);
        values.put(ChatContract.Messages.ATTACHMENT,
                attachment == null ? null : attachment.file().getName());
        values.put(ChatContract.Messages.CREATED_AT, now);
        return helper.getWritableDatabase().insert(ChatContract.Messages.TABLE, null, values);
    }

    List<ChatMessage> selectBySession(long sessionId) {
        List<ChatMessage> messages = new ArrayList<>();
        try (Cursor cursor = helper.getReadableDatabase().query(
                ChatContract.Messages.TABLE, COLUMNS,
                ChatContract.Messages.SESSION_ID + " = ?", new String[]{String.valueOf(sessionId)},
                null, null, ChatContract.Messages.ID + " ASC")) {
            while (cursor.moveToNext()) {
                messages.add(map(cursor));
            }
        }
        return messages;
    }

    /** File names of every attachment still in use. */
    Set<String> attachmentNames() {
        Set<String> names = new HashSet<>();
        try (Cursor cursor = helper.getReadableDatabase().query(
                ChatContract.Messages.TABLE, new String[]{ChatContract.Messages.ATTACHMENT},
                ChatContract.Messages.ATTACHMENT + " IS NOT NULL", null, null, null, null)) {
            while (cursor.moveToNext()) {
                names.add(cursor.getString(0));
            }
        }
        return names;
    }

    private ChatMessage map(Cursor cursor) {
        String attachment = cursor.getString(
                cursor.getColumnIndexOrThrow(ChatContract.Messages.ATTACHMENT));
        return new ChatMessage(
                cursor.getLong(cursor.getColumnIndexOrThrow(ChatContract.Messages.ID)),
                cursor.getLong(cursor.getColumnIndexOrThrow(ChatContract.Messages.SESSION_ID)),
                MessageRole.from(cursor.getString(cursor.getColumnIndexOrThrow(ChatContract.Messages.ROLE))),
                cursor.getString(cursor.getColumnIndexOrThrow(ChatContract.Messages.CONTENT)),
                attachment == null ? null : attachments.resolve(attachment),
                cursor.getLong(cursor.getColumnIndexOrThrow(ChatContract.Messages.CREATED_AT)));
    }
}
