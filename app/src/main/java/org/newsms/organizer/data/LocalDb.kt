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
        createMoneyTables(db)
        addArchive(db)
        addMms(db)
        createEventTables(db)
    }

    /** Version 5: trips and appointments read from SMS, plus your changes to them. */
    private fun createEventTables(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS events (message_id INTEGER NOT NULL, leg INTEGER NOT NULL, kind INTEGER NOT NULL, " +
                "status INTEGER NOT NULL, ref TEXT, number TEXT, day INTEGER, minute INTEGER, route TEXT, seats TEXT, place TEXT, " +
                "PRIMARY KEY (message_id, leg))"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS event_user (event_key TEXT PRIMARY KEY, hidden INTEGER NOT NULL DEFAULT 0, day INTEGER, " +
                "minute INTEGER, edited_at INTEGER NOT NULL DEFAULT 0, reminded INTEGER NOT NULL DEFAULT 0, reminded_for INTEGER)"
        )
    }

    /** Version 4: picture/group messages (references into the phone's MMS storage; attachments stay there). */
    private fun addMms(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN mms_id INTEGER")
        db.execSQL("ALTER TABLE messages ADD COLUMN attachments TEXT")
        db.execSQL("ALTER TABLE messages ADD COLUMN sender TEXT")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_mms_id ON messages(mms_id)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS mms_pending (location TEXT PRIMARY KEY, tx_id TEXT, sender TEXT, sub_id INTEGER, " +
                "received INTEGER NOT NULL, expiry INTEGER, attempts INTEGER NOT NULL DEFAULT 0, state INTEGER NOT NULL DEFAULT 0)"
        )
    }

    /**
     * Version 3: archived flag. 0 = normal, 1 = archived (hidden from tabs and search, never deleted),
     * 2 = restored by you, so automatic archiving leaves it alone.
     */
    private fun addArchive(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE messages ADD COLUMN archived INTEGER NOT NULL DEFAULT 0")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_cat_archived_date ON messages(category, archived, date)")
    }

    /** Version 2: money details read from bank SMS, plus your bill choices (paid / hidden). */
    private fun createMoneyTables(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS money (message_id INTEGER PRIMARY KEY, kind INTEGER NOT NULL, amount INTEGER, " +
                "account TEXT, channel TEXT, merchant TEXT, bill_type TEXT, due_day INTEGER)"
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_money_kind ON money(kind)")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS money_user (message_id INTEGER PRIMARY KEY, paid INTEGER NOT NULL DEFAULT 0, " +
                "ignored INTEGER NOT NULL DEFAULT 0, reminded INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE TABLE IF NOT EXISTS money_meta (k TEXT PRIMARY KEY, v INTEGER NOT NULL)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Only ever add; never drop or rewrite message data.
        if (oldVersion < 2) createMoneyTables(db)
        if (oldVersion < 3) addArchive(db)
        if (oldVersion < 4) addMms(db)
        if (oldVersion < 5) createEventTables(db)
    }

    companion object {
        const val VERSION = 5
    }
}
