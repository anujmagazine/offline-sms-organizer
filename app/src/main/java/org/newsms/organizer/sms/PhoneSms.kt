package org.newsms.organizer.sms

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.Telephony
import org.newsms.organizer.data.PhoneRef
import org.newsms.organizer.data.RawSms
import org.newsms.organizer.data.SmsType

/** Access to the phone's own SMS database (Android's Telephony provider). */
object PhoneSms {

    /**
     * New messages are those with a higher id, or a date after `since`. The date matters because Android
     * reuses the id of the newest SMS once it's deleted, so a new message can arrive with an id already seen.
     */
    private const val NEWER = "(${Telephony.Sms._ID} > ? OR ${Telephony.Sms.DATE} > ?)"

    fun count(context: Context, afterId: Long = 0, since: Long = Long.MAX_VALUE): Int =
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms._ID),
            NEWER, arrayOf(afterId.toString(), since.toString()), null
        )?.use { it.count } ?: 0

    /** Ids of every message this app would copy (not drafts, not entries without a sender). Read-only. */
    fun ids(context: Context): List<Long> =
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms._ID),
            "${Telephony.Sms.TYPE} != ${SmsType.DRAFT} AND ${Telephony.Sms.ADDRESS} IS NOT NULL AND TRIM(${Telephony.Sms.ADDRESS}) != ''",
            null, null
        )?.use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }.orEmpty()

    /**
     * Reads messages with id > [afterId] or dated after [since], oldest first, in batches. Read-only.
     * Returns how many rows could not be read.
     */
    fun read(context: Context, afterId: Long, since: Long = Long.MAX_VALUE, batchSize: Int = 500, onBatch: (List<RawSms>) -> Unit): Int {
        var errors = 0
        val projection = arrayOf(
            Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE,
            Telephony.Sms.DATE_SENT, Telephony.Sms.TYPE, Telephony.Sms.READ, Telephony.Sms.SUBSCRIPTION_ID,
        )
        val cursor = try {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI, projection,
                NEWER, arrayOf(afterId.toString(), since.toString()), "${Telephony.Sms._ID} ASC"
            )
        } catch (e: SecurityException) {
            throw e
        } catch (e: RuntimeException) {
            // Some phones lack the sub_id column, and don't all report it the same way.
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI, projection.copyOf(projection.size - 1).requireNoNulls(),
                NEWER, arrayOf(afterId.toString(), since.toString()), "${Telephony.Sms._ID} ASC"
            )
        } ?: return 0

        cursor.use { c ->
            val iId = c.getColumnIndex(Telephony.Sms._ID)
            val iAddr = c.getColumnIndex(Telephony.Sms.ADDRESS)
            val iBody = c.getColumnIndex(Telephony.Sms.BODY)
            val iDate = c.getColumnIndex(Telephony.Sms.DATE)
            val iSent = c.getColumnIndex(Telephony.Sms.DATE_SENT)
            val iType = c.getColumnIndex(Telephony.Sms.TYPE)
            val iRead = c.getColumnIndex(Telephony.Sms.READ)
            val iSub = c.getColumnIndex(Telephony.Sms.SUBSCRIPTION_ID)
            val batch = ArrayList<RawSms>(batchSize)
            while (c.moveToNext()) {
                try {
                    val type = c.getInt(iType)
                    val address = c.getString(iAddr)
                    if (type == SmsType.DRAFT || address.isNullOrBlank()) continue
                    batch += RawSms(
                        systemId = c.getLong(iId),
                        address = address,
                        body = c.getString(iBody) ?: "",
                        date = c.getLong(iDate),
                        dateSent = if (iSent >= 0) c.getLong(iSent) else 0L,
                        type = type,
                        read = c.getInt(iRead) == 1,
                        subId = if (iSub >= 0 && !c.isNull(iSub)) c.getInt(iSub) else -1,
                    )
                } catch (e: Exception) {
                    errors++
                }
                if (batch.size >= batchSize) {
                    onBatch(ArrayList(batch))
                    batch.clear()
                }
            }
            if (batch.isNotEmpty()) onBatch(batch)
        }
        return errors
    }

    /** Writes a received SMS into the phone's database (only allowed for the default SMS app). */
    fun insertInbox(context: Context, address: String, body: String, date: Long, dateSent: Long, subId: Int): Long? =
        runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, date)
                put(Telephony.Sms.DATE_SENT, dateSent)
                put(Telephony.Sms.READ, 0)
                put(Telephony.Sms.SEEN, 0)
            }
            insert(context, Telephony.Sms.Inbox.CONTENT_URI, values, subId)
        }.getOrNull()

    /** Saving the message matters more than remembering its SIM, which some phones refuse to store. */
    private fun insert(context: Context, uri: android.net.Uri, values: ContentValues, subId: Int): Long? {
        fun save(v: ContentValues) = runCatching { context.contentResolver.insert(uri, v)?.let { ContentUris.parseId(it) } }.getOrNull()
        val withSim = if (subId >= 0) save(ContentValues(values).apply { put(Telephony.Sms.SUBSCRIPTION_ID, subId) }) else null
        return withSim ?: save(values)
    }

    /** Writes an outgoing SMS into the phone's database (default SMS app only). */
    fun insertOutbox(context: Context, address: String, body: String, date: Long, subId: Int): Long? =
        runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, date)
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
            }
            insert(context, Telephony.Sms.Outbox.CONTENT_URI, values, subId)
        }.getOrNull()

    /** With a [date], only the message that also has that date is changed: Android can reuse the id of a deleted one. */
    fun setType(context: Context, systemId: Long, type: Int, date: Long? = null) {
        runCatching {
            context.contentResolver.update(
                ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, systemId),
                ContentValues().apply { put(Telephony.Sms.TYPE, type) },
                date?.let { "${Telephony.Sms.DATE} = $it" }, null
            )
        }
    }

    /** Of [refs], the ones the phone's database says have been read. Read-only. */
    fun nowRead(context: Context, refs: List<PhoneRef>): List<PhoneRef> {
        val asked = refs.toHashSet()
        val out = ArrayList<PhoneRef>()
        for (chunk in refs.chunked(300)) {
            runCatching {
                context.contentResolver.query(
                    Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms._ID, Telephony.Sms.DATE),
                    "${Telephony.Sms._ID} IN (${chunk.joinToString(",") { it.systemId.toString() }}) AND ${Telephony.Sms.READ} = 1", null, null
                )?.use { c -> while (c.moveToNext()) PhoneRef(c.getLong(0), c.getLong(1)).let { if (it in asked) out += it } }
            }
        }
        return out
    }

    fun markRead(context: Context, systemIds: List<Long>) {
        for (chunk in systemIds.chunked(300)) {
            runCatching {
                context.contentResolver.update(
                    Telephony.Sms.CONTENT_URI,
                    ContentValues().apply {
                        put(Telephony.Sms.READ, 1)
                        put(Telephony.Sms.SEEN, 1)
                    },
                    "${Telephony.Sms._ID} IN (${chunk.joinToString(",")})", null
                )
            }
        }
    }

    /**
     * Deletes messages from the phone (default SMS app only). Each one must match on date as well as id:
     * Android can give a deleted message's id to a new one, and that one must never be deleted by mistake.
     */
    fun delete(context: Context, refs: List<PhoneRef>): Int {
        var n = 0
        for (chunk in refs.chunked(100)) {
            n += runCatching {
                context.contentResolver.delete(Telephony.Sms.CONTENT_URI, deleteSelection(chunk), null)
            }.getOrDefault(0)
        }
        return n
    }

    internal fun deleteSelection(refs: List<PhoneRef>): String =
        refs.joinToString(" OR ") { "(${Telephony.Sms._ID} = ${it.systemId} AND ${Telephony.Sms.DATE} = ${it.date})" }
}
