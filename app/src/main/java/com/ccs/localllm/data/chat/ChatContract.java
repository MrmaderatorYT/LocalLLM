package com.ccs.localllm.data.chat;

/** Table and column names of the chat history database. */
final class ChatContract {

    private ChatContract() {
    }

    static final class Sessions {
        static final String TABLE = "sessions";
        static final String ID = "_id";
        static final String TITLE = "title";
        static final String MODEL_NAME = "model_name";
        static final String CREATED_AT = "created_at";
        static final String UPDATED_AT = "updated_at";

        static final String CREATE = "CREATE TABLE " + TABLE + " ("
                + ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + TITLE + " TEXT NOT NULL, "
                + MODEL_NAME + " TEXT NOT NULL DEFAULT '', "
                + CREATED_AT + " INTEGER NOT NULL, "
                + UPDATED_AT + " INTEGER NOT NULL)";

        private Sessions() {
        }
    }

    static final class Messages {
        static final String TABLE = "messages";
        static final String ID = "_id";
        static final String SESSION_ID = "session_id";
        static final String ROLE = "role";
        static final String CONTENT = "content";
        /** File name inside the attachment store, or NULL. */
        static final String ATTACHMENT = "attachment";
        static final String CREATED_AT = "created_at";

        static final String CREATE = "CREATE TABLE " + TABLE + " ("
                + ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + SESSION_ID + " INTEGER NOT NULL, "
                + ROLE + " TEXT NOT NULL, "
                + CONTENT + " TEXT NOT NULL, "
                + ATTACHMENT + " TEXT, "
                + CREATED_AT + " INTEGER NOT NULL, "
                + "FOREIGN KEY (" + SESSION_ID + ") REFERENCES "
                + Sessions.TABLE + "(" + Sessions.ID + ") ON DELETE CASCADE)";

        static final String ADD_ATTACHMENT =
                "ALTER TABLE " + TABLE + " ADD COLUMN " + ATTACHMENT + " TEXT";

        static final String CREATE_INDEX = "CREATE INDEX idx_messages_session ON "
                + TABLE + "(" + SESSION_ID + ")";

        private Messages() {
        }
    }
}
