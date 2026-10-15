package com.ccs.localllm.data.chat;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteOpenHelper;

import com.ccs.localllm.model.ChatMessage;
import com.ccs.localllm.model.MessageRole;

import java.util.ArrayList;
import java.util.List;

/** Reads and writes rows of the {@code messages} table. */
final class MessageDao {

    private static final String[] COLUMNS = {
            ChatContract.Messages.ID,
            ChatContract.Messages.SESSION_ID,
            ChatContract.Messages.ROLE,
            ChatContract.Messages.CONTENT,
            ChatContract.Messages.CREATED_AT
    };

    private final SQLiteOpenHelper helper;

    MessageDao(SQLiteOpenHelper helper) {
        this.helper = helper;
    }

    long insert(long sessionId, MessageRole role, String content, long now) {
        ContentValues values = new ContentValues();
        values.put(ChatContract.Messages.SESSION_ID, sessionId);
        values.put(ChatContract.Messages.ROLE, role.name());
        values.put(ChatContract.Messages.CONTENT, content);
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

    int countBySession(long sessionId) {
        try (Cursor cursor = helper.getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM " + ChatContract.Messages.TABLE
                        + " WHERE " + ChatContract.Messages.SESSION_ID + " = ?",
                new String[]{String.valueOf(sessionId)})) {
            return cursor.moveToFirst() ? cursor.getInt(0) : 0;
        }
    }

    private ChatMessage map(Cursor cursor) {
        return new ChatMessage(
                cursor.getLong(cursor.getColumnIndexOrThrow(ChatContract.Messages.ID)),
                cursor.getLong(cursor.getColumnIndexOrThrow(ChatContract.Messages.SESSION_ID)),
                MessageRole.from(cursor.getString(cursor.getColumnIndexOrThrow(ChatContract.Messages.ROLE))),
                cursor.getString(cursor.getColumnIndexOrThrow(ChatContract.Messages.CONTENT)),
                cursor.getLong(cursor.getColumnIndexOrThrow(ChatContract.Messages.CREATED_AT)));
    }
}
