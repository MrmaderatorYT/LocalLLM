package com.ccs.localllm.data.chat;

import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.ccs.localllm.model.ChatSession;

import java.util.ArrayList;
import java.util.List;

/** Reads and writes rows of the {@code sessions} table. */
final class SessionDao {

    private static final String SELECT_WITH_COUNT =
            "SELECT s." + ChatContract.Sessions.ID + " AS id, "
                    + "s." + ChatContract.Sessions.TITLE + " AS title, "
                    + "s." + ChatContract.Sessions.MODEL_NAME + " AS model_name, "
                    + "s." + ChatContract.Sessions.CREATED_AT + " AS created_at, "
                    + "s." + ChatContract.Sessions.UPDATED_AT + " AS updated_at, "
                    + "(SELECT COUNT(*) FROM " + ChatContract.Messages.TABLE + " m "
                    + "WHERE m." + ChatContract.Messages.SESSION_ID + " = s." + ChatContract.Sessions.ID
                    + ") AS message_count "
                    + "FROM " + ChatContract.Sessions.TABLE + " s ";

    private final SQLiteOpenHelper helper;

    SessionDao(SQLiteOpenHelper helper) {
        this.helper = helper;
    }

    long insert(String title, String modelName, long now) {
        ContentValues values = new ContentValues();
        values.put(ChatContract.Sessions.TITLE, title);
        values.put(ChatContract.Sessions.MODEL_NAME, modelName);
        values.put(ChatContract.Sessions.CREATED_AT, now);
        values.put(ChatContract.Sessions.UPDATED_AT, now);
        return helper.getWritableDatabase().insert(ChatContract.Sessions.TABLE, null, values);
    }

    List<ChatSession> selectAll() {
        List<ChatSession> sessions = new ArrayList<>();
        String sql = SELECT_WITH_COUNT + "ORDER BY s." + ChatContract.Sessions.UPDATED_AT + " DESC";
        try (Cursor cursor = helper.getReadableDatabase().rawQuery(sql, null)) {
            while (cursor.moveToNext()) {
                sessions.add(map(cursor));
            }
        }
        return sessions;
    }

    ChatSession selectById(long id) {
        String sql = SELECT_WITH_COUNT + "WHERE s." + ChatContract.Sessions.ID + " = ?";
        try (Cursor cursor = helper.getReadableDatabase()
                .rawQuery(sql, new String[]{String.valueOf(id)})) {
            return cursor.moveToFirst() ? map(cursor) : null;
        }
    }

    void update(long id, ContentValues values) {
        helper.getWritableDatabase().update(ChatContract.Sessions.TABLE, values,
                ChatContract.Sessions.ID + " = ?", new String[]{String.valueOf(id)});
    }

    void delete(long id) {
        helper.getWritableDatabase().delete(ChatContract.Sessions.TABLE,
                ChatContract.Sessions.ID + " = ?", new String[]{String.valueOf(id)});
    }

    void deleteEmptySessions() {
        SQLiteDatabase database = helper.getWritableDatabase();
        database.delete(ChatContract.Sessions.TABLE,
                ChatContract.Sessions.ID + " NOT IN (SELECT DISTINCT "
                        + ChatContract.Messages.SESSION_ID + " FROM " + ChatContract.Messages.TABLE + ")",
                null);
    }

    private ChatSession map(Cursor cursor) {
        return new ChatSession(
                cursor.getLong(cursor.getColumnIndexOrThrow("id")),
                cursor.getString(cursor.getColumnIndexOrThrow("title")),
                cursor.getString(cursor.getColumnIndexOrThrow("model_name")),
                cursor.getLong(cursor.getColumnIndexOrThrow("created_at")),
                cursor.getLong(cursor.getColumnIndexOrThrow("updated_at")),
                cursor.getInt(cursor.getColumnIndexOrThrow("message_count")));
    }
}
