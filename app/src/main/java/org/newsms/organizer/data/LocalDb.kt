package org.newsms.organizer.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * The app's own database (inside the app's private storage).
 *
 * The phone's SMS database stays the master copy of your messages; this database adds
 * categories, OTPs, search and your sender choices, and also holds messages imported
 * from backup files.
 *
 * Schema changes in future versions MUST be done in onUpgrade without dropping data.
 */
class LocalDb(context: Context, name: String? = "new_sms.db") :
    SQLiteOpenHelper(context, name, null, VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                system_id INTEGER,
                address TEXT NOT NULL,
                thread_key TEXT NOT NULL,
                body TEXT NOT NULL,
                date INTEGER NOT NULL,
                date_sent INTEGER NOT NULL DEFAULT 0,
                type INTEGER NOT NULL,
                read INTEGER NOT NULL DEFAULT 0,
                sub_id INTEGER NOT NULL DEFAULT -1,
                category TEXT NOT NULL,
                otp TEXT,
                source INTEGER NOT NULL,
                dedup_key TEXT NOT NULL UNIQUE
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_thread_date ON messages(thread_key, date)")
        db.execSQL("CREATE INDEX idx_cat_thread_date ON messages(category, thread_key, date)")
        db.execSQL("CREATE INDEX idx_system_id ON messages(system_id)")
        db.execSQL("CREATE INDEX idx_unread ON messages(read, type)")

        // Full-text search index, kept in step with the messages table by triggers.
        db.execSQL("CREATE VIRTUAL TABLE messages_fts USING fts4(content='messages', body, address)")
        db.execSQL(
            "CREATE TRIGGER messages_ai AFTER INSERT ON messages BEGIN " +
                "INSERT INTO messages_fts(docid, body, address) VALUES (new.id, new.body, new.address); END"
        )
        db.execSQL(
            "CREATE TRIGGER messages_bd BEFORE DELETE ON messages BEGIN " +
                "DELETE FROM messages_fts WHERE docid = old.id; END"
        )
        db.execSQL(
            "CREATE TRIGGER messages_bu BEFORE UPDATE OF body, address ON messages BEGIN " +
                "DELETE FROM messages_fts WHERE docid = old.id; END"
        )
        db.execSQL(
            "CREATE TRIGGER messages_au AFTER UPDATE OF body, address ON messages BEGIN " +
                "INSERT INTO messages_fts(docid, body, address) VALUES (new.id, new.body, new.address); END"
        )

        db.execSQL(
            "CREATE TABLE sender_rules (thread_key TEXT PRIMARY KEY, category TEXT, blocked INTEGER NOT NULL DEFAULT 0)"
        )
        // Messages you deleted, so a later re-scan or re-import does not bring them back.
        db.execSQL("CREATE TABLE deleted_keys (dedup_key TEXT PRIMARY KEY)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the first schema. Add non-destructive migrations here.
    }

    companion object {
        const val VERSION = 1
    }
}
