package org.newsms.organizer.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import org.newsms.organizer.core.Category
import org.newsms.organizer.core.MoneyBill
import org.newsms.organizer.core.MoneyKind
import org.newsms.organizer.core.MoneyMath
import org.newsms.organizer.core.MoneyParser
import org.newsms.organizer.core.MoneySummary
import org.newsms.organizer.core.MoneyTxn

/**
 * Money details read from bank and biller SMS, kept in the app's own database.
 *
 * Every incoming business SMS is read once (in order of id) and the result stored in `money`.
 * Screens only use messages that are currently in the Transactions category, so moving a
 * sender to another category, or deleting a message, takes effect immediately.
 * Call from a background thread.
 */
class MoneyStore(private val helper: LocalDb) {
    private val db: SQLiteDatabase get() = helper.writableDatabase
    private val lock = Any()

    private fun meta(k: String): Long =
        db.rawQuery("SELECT v FROM money_meta WHERE k = ?", arrayOf(k)).use { if (it.moveToFirst()) it.getLong(0) else 0L }

    private fun setMeta(k: String, v: Long) {
        db.execSQL("INSERT OR REPLACE INTO money_meta(k, v) VALUES (?, ?)", arrayOf<Any>(k, v))
    }

    /** Reads messages not read yet. Re-reads everything when the parser has changed. Returns how many were read. */
    fun indexNew(): Int = synchronized(lock) {
        if (meta("version") != MoneyParser.VERSION.toLong()) {
            db.execSQL("DELETE FROM money")
            setMeta("last_id", 0)
            setMeta("version", MoneyParser.VERSION.toLong())
        }
        var lastId = meta("last_id")
        var total = 0
        while (true) {
            val rows = db.rawQuery(
                "SELECT id, address, body, date FROM messages WHERE id > ? AND type = ? AND mms_id IS NULL ORDER BY id LIMIT 1000",
                arrayOf(lastId.toString(), SmsType.INBOX.toString())
            ).use { c -> buildList { while (c.moveToNext()) add(Row(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3))) } }
            if (rows.isEmpty()) break
            val d = db
            d.beginTransaction()
            try {
                for (r in rows) {
                    val info = runCatching { MoneyParser.parse(r.address, r.body, r.date) }
                        .onFailure { logFailure(it) }.getOrNull() ?: continue
                    d.insertWithOnConflict("money", null, ContentValues().apply {
                        put("message_id", r.id)
                        put("kind", info.kind.code)
                        put("amount", info.amountPaise)
                        put("account", info.account)
                        put("channel", info.channel)
                        put("merchant", info.merchant)
                        put("bill_type", info.billType)
                        put("due_day", info.dueEpochDay)
                    }, SQLiteDatabase.CONFLICT_REPLACE)
                }
                lastId = rows.last().id
                setMeta("last_id", lastId)
                d.setTransactionSuccessful()
            } finally {
                d.endTransaction()
            }
            total += rows.size
        }
        total
    }

    private var failureLogged = false

    /** Logs only the kind of error, never message text. */
    private fun logFailure(e: Throwable) {
        if (failureLogged) return
        failureLogged = true
        var c: Throwable? = e
        while (c != null) {
            val extra = (c as? java.util.regex.PatternSyntaxException)?.let { " ${it.description} at ${it.index} in ${it.pattern}" } ?: ""
            android.util.Log.w("MoneyStore", "Could not read a bank SMS: ${c.javaClass.name}$extra")
            c = c.cause
        }
    }

    private data class Row(val id: Long, val address: String, val body: String, val date: Long)

    private val visible =
        "FROM money f JOIN messages m ON m.id = f.message_id LEFT JOIN money_user u ON u.message_id = f.message_id " +
            "WHERE m.category = '${Category.TRANSACTIONS.name}' AND IFNULL(u.ignored, 0) = 0"

    /** Money in and out between [start] (inclusive) and [end] (exclusive), as epoch millis. */
    fun summary(start: Long, end: Long): MoneySummary {
        val txns = db.rawQuery(
            "SELECT f.message_id, m.thread_key, m.address, m.date, f.kind, f.amount, f.account, f.channel, f.merchant $visible " +
                "AND f.kind IN (${MoneyKind.DEBIT.code}, ${MoneyKind.CREDIT.code}) AND f.amount IS NOT NULL " +
                "AND m.date >= ? AND m.date < ? ORDER BY m.date",
            arrayOf(start.toString(), end.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    MoneyTxn(
                        messageId = c.getLong(0), threadKey = c.getString(1), address = c.getString(2), date = c.getLong(3),
                        kind = MoneyKind.of(c.getInt(4)) ?: continue, amountPaise = c.getLong(5),
                        account = c.getString(6), channel = c.getString(7), merchant = c.getString(8),
                    )
                )
            }
        }
        return MoneyMath.summarize(txns)
    }

    /** Bills still to pay, soonest first. */
    fun openBills(todayEpochDay: Long): List<MoneyBill> {
        val since = (todayEpochDay - 120) * 86_400_000L
        val bills = db.rawQuery(
            "SELECT f.message_id, m.thread_key, m.address, m.date, f.amount, f.bill_type, f.due_day, f.account $visible " +
                "AND f.kind = ${MoneyKind.BILL.code} AND f.due_day IS NOT NULL AND m.date >= ?",
            arrayOf(since.toString())
        ).use { c ->
            buildList {
                while (c.moveToNext()) add(
                    MoneyBill(
                        messageId = c.getLong(0), threadKey = c.getString(1), address = c.getString(2), date = c.getLong(3),
                        amountPaise = if (c.isNull(4)) null else c.getLong(4), billType = c.getString(5) ?: "Bill",
                        dueEpochDay = c.getLong(6), account = c.getString(7),
                    )
                )
            }
        }
        val acks = db.rawQuery(
            "SELECT m.thread_key, m.date FROM money f JOIN messages m ON m.id = f.message_id " +
                "WHERE f.kind = ${MoneyKind.PAYMENT_RECEIVED.code} AND m.date >= ?",
            arrayOf(since.toString())
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getLong(1)) } }
        val paid = db.rawQuery("SELECT message_id FROM money_user WHERE paid = 1", null)
            .use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }
        return MoneyMath.openBills(bills, acks, paid, todayEpochDay)
    }

    private fun setUser(messageId: Long, column: String, value: Int) {
        db.execSQL("INSERT OR IGNORE INTO money_user(message_id) VALUES (?)", arrayOf<Any>(messageId))
        db.execSQL("UPDATE money_user SET $column = ? WHERE message_id = ?", arrayOf<Any>(value, messageId))
    }

    fun markPaid(messageId: Long) = setUser(messageId, "paid", 1)

    /** "Not a transaction": hide it from totals. */
    fun hide(messageId: Long) = setUser(messageId, "ignored", 1)

    fun reminded(messageId: Long): Int =
        db.rawQuery("SELECT reminded FROM money_user WHERE message_id = ?", arrayOf(messageId.toString()))
            .use { if (it.moveToFirst()) it.getInt(0) else 0 }

    fun setReminded(messageId: Long, stage: Int) = setUser(messageId, "reminded", stage)
}
