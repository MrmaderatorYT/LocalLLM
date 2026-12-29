package com.ccs.localllm.data.chat;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

/** Creates and upgrades the chat history schema. */
final class ChatDatabase extends SQLiteOpenHelper {

    private static final String NAME = "chat_history.db";
    private static final int VERSION = 2;

    ChatDatabase(Context context) {
        super(context, NAME, null, VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase database) {
        database.execSQL(ChatContract.Sessions.CREATE);
        database.execSQL(ChatContract.Messages.CREATE);
        database.execSQL(ChatContract.Messages.CREATE_INDEX);
    }

    @Override
    public void onConfigure(SQLiteDatabase database) {
        super.onConfigure(database);
        database.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
        if (oldVersion < 2) {
            database.execSQL(ChatContract.Messages.ADD_ATTACHMENT);
        }
    }
}
