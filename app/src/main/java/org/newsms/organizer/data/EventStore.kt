package org.newsms.organizer.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import org.newsms.organizer.core.Category
import org.newsms.organizer.core.EventInfo
import org.newsms.organizer.core.EventKind
import org.newsms.organizer.core.EventMath
import org.newsms.organizer.core.EventMsg
import org.newsms.organizer.core.EventParser
import org.newsms.organizer.core.EventStatus
import org.newsms.organizer.core.EventUser
import org.newsms.organizer.core.UpcomingEvent
import java.time.LocalDateTime

/**
 * Trips and appointments read from SMS, kept in the app's own database. Works like [MoneyStore]: each
 * message is read once, and moving a sender to Spam or deleting a message takes effect immediately.
 * Call from a background thread.
 */
class EventStore(private val helper: LocalDb) {
    private val db: SQLiteDatabase get() = helper.writableDatabase
    private val lock = Any()

    private fun meta(k: String): Long =
        db.rawQuery("SELECT v FROM money_meta WHERE k = ?", arrayOf(k)).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    private fun setMeta(k: String, v: Long) {
        db.execSQL("INSERT OR REPLACE INTO money_meta(k, v) VALUES (?, ?)", arrayOf<Any>(k, v))
    }

    private class Row(val id: Long, val address: String, val body: String, val date: Long)

    /** Reads messages not read yet (only the last [DAYS] days; older ones can't be about something ahead). */
    fun indexNew(now: Long = System.currentTimeMillis()): Int = synchronized(lock) {
        if (meta("ev_version") != EventParser.VERSION.toLong()) {
            db.execSQL("DELETE FROM events")
            setMeta("ev_last_id", 0)
            setMeta("ev_version", EventParser.VERSION.toLong())
        }
        var lastId = meta("ev_last_id")
        var total = 0
        while (true) {
            val rows = db.rawQuery(
                "SELECT id, address, body, date FROM messages WHERE id > ? AND type = ${SmsType.INBOX} AND mms_id IS NULL AND date > ? ORDER BY id LIMIT 500",
                arrayOf(lastId.toString(), (now - DAYS * 86_400_000L).toString())
            ).use { c -> buildList { while (c.moveToNext()) add(Row(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))) } }
            if (rows.isEmpty()) break
            val d = db
            d.beginTransaction()
            try {
                for (r in rows) {
                    val infos = runCatching { EventParser.parse(r.address, r.body, r.date) }
                        .onFailure { android.util.Log.w("EventStore", "Could not read an SMS: ${it.javaClass.name}") } // never the text
                        .getOrNull() ?: continue
                    infos.forEachIndexed { i, e ->
                        d.insertWithOnConflict("events", null, ContentValues().apply {
                            put("message_id", r.id); put("leg", i); put("kind", e.kind.code); put("status", e.status.code)
                            put("ref", e.ref); put("number", e.number); put("day", e.day); put("minute", e.minute)
                            put("route", e.route); put("seats", e.seats); put("place", e.place)
                        }, SQLiteDatabase.CONFLICT_REPLACE)
                    }
                }
                lastId = rows.last().id
                setMeta("ev_last_id", lastId)
                d.setTransactionSuccessful()
            } finally {
                d.endTransaction()
            }
            total += rows.size
        }
        total
    }

    /** Trips and appointments still ahead, soonest first, cancelled ones included. */
    fun upcoming(now: LocalDateTime = LocalDateTime.now()): List<UpcomingEvent> {
        val msgs = db.rawQuery(
            "SELECT e.message_id, m.thread_key, m.address, m.date, e.kind, e.status, e.ref, e.number, e.day, e.minute, e.route, e.seats, e.place " +
                "FROM events e JOIN messages m ON m.id = e.message_id " +
                "WHERE m.category NOT IN ('${Category.SPAM.name}', '${Category.PROMOTIONS.name}') ORDER BY m.date, m.id, e.leg", null
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    EventMsg(
                        c.getLong(0), c.getString(1), c.getString(2), c.getLong(3),
                        EventInfo(
                            EventKind.of(c.getInt(4)) ?: continue, EventStatus.of(c.getInt(5)), c.getString(6), c.getString(7),
                            c.longOrNull(8), c.longOrNull(9)?.toInt(), c.getString(10), c.getString(11), c.getString(12),
                        )
                    )
                )
            }
        }
        if (msgs.isEmpty()) return emptyList()
        val user = db.rawQuery("SELECT event_key, hidden, day, minute, edited_at FROM event_user", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), EventUser(c.getInt(1) == 1, c.longOrNull(2), c.longOrNull(3)?.toInt(), c.getLong(4))) }
        }
        return EventMath.resolve(msgs, user).filter { EventMath.isUpcoming(it, now) }
            .sortedWith(compareBy({ it.day }, { it.minute ?: -1 }))
    }

    private fun Cursor.longOrNull(i: Int): Long? = if (isNull(i)) null else getLong(i)

    private fun setUser(key: String, values: ContentValues) {
        db.execSQL("INSERT OR IGNORE INTO event_user(event_key) VALUES (?)", arrayOf<Any>(key))
        db.update("event_user", values, "event_key = ?", arrayOf(key))
    }

    /** Takes an entry off the Upcoming list. The SMS itself stays. */
    fun setHidden(key: String, hidden: Boolean) = setUser(key, ContentValues().apply { put("hidden", if (hidden) 1 else 0) })

    fun setWhen(key: String, day: Long, minute: Int?, now: Long = System.currentTimeMillis()) = setUser(key, ContentValues().apply {
        put("day", day); put("minute", minute); put("edited_at", now)
    })

    private fun slot(e: UpcomingEvent) = e.day * 1441 + (e.minute ?: 1440)

    /** Last reminder shown for this event at its current date and time (a changed time starts over). */
    fun reminded(e: UpcomingEvent): Int =
        db.rawQuery("SELECT reminded FROM event_user WHERE event_key = ? AND reminded_for = ?", arrayOf(e.key, slot(e).toString()))
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun setReminded(e: UpcomingEvent, stage: Int) =
        setUser(e.key, ContentValues().apply { put("reminded", stage); put("reminded_for", slot(e)) })

    companion object {
        private const val DAYS = 370L
    }
}
