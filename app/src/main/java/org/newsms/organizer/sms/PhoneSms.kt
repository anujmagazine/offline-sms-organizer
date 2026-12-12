package org.newsms.organizer.sms

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.provider.Telephony
import org.newsms.organizer.data.RawSms
import org.newsms.organizer.data.SmsType

/** Access to the phone's own SMS database (Android's Telephony provider). */
object PhoneSms {

    fun count(context: Context, afterId: Long = 0): Int =
        context.contentResolver.query(
            Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms._ID),
            "${Telephony.Sms._ID} > ?", arrayOf(afterId.toString()), null
        )?.use { it.count } ?: 0

    /**
     * Reads messages with id > [afterId], oldest first, in batches. Read-only.
     * Returns how many rows could not be read.
     */
    fun read(context: Context, afterId: Long, batchSize: Int = 500, onBatch: (List<RawSms>) -> Unit): Int {
        var errors = 0
        val projection = arrayOf(
            Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE,
            Telephony.Sms.DATE_SENT, Telephony.Sms.TYPE, Telephony.Sms.READ, Telephony.Sms.SUBSCRIPTION_ID,
        )
        val cursor = try {
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI, projection,
                "${Telephony.Sms._ID} > ?", arrayOf(afterId.toString()), "${Telephony.Sms._ID} ASC"
            )
        } catch (e: IllegalArgumentException) {
            // Some phones lack the sub_id column.
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI, projection.copyOf(projection.size - 1).requireNoNulls(),
                "${Telephony.Sms._ID} > ?", arrayOf(afterId.toString()), "${Telephony.Sms._ID} ASC"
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
                if (subId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, subId)
            }
            context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)?.let { ContentUris.parseId(it) }
        }.getOrNull()

    /** Writes an outgoing SMS into the phone's database (default SMS app only). */
    fun insertOutbox(context: Context, address: String, body: String, date: Long, subId: Int): Long? =
        runCatching {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, address)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, date)
                put(Telephony.Sms.READ, 1)
                put(Telephony.Sms.SEEN, 1)
                if (subId >= 0) put(Telephony.Sms.SUBSCRIPTION_ID, subId)
            }
            context.contentResolver.insert(Telephony.Sms.Outbox.CONTENT_URI, values)?.let { ContentUris.parseId(it) }
        }.getOrNull()

    fun setType(context: Context, systemId: Long, type: Int) {
        runCatching {
            context.contentResolver.update(
                ContentUris.withAppendedId(Telephony.Sms.CONTENT_URI, systemId),
                ContentValues().apply { put(Telephony.Sms.TYPE, type) }, null, null
            )
        }
    }

    /** Of [systemIds], the ones still unread in the phone's database. Read-only. */
    fun stillUnread(context: Context, systemIds: List<Long>): Set<Long> {
        val out = HashSet<Long>()
        for (chunk in systemIds.chunked(300)) {
            runCatching {
                context.contentResolver.query(
                    Telephony.Sms.CONTENT_URI, arrayOf(Telephony.Sms._ID),
                    "${Telephony.Sms._ID} IN (${chunk.joinToString(",")}) AND ${Telephony.Sms.READ} = 0", null, null
                )?.use { c -> while (c.moveToNext()) out += c.getLong(0) }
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

    fun delete(context: Context, systemIds: List<Long>): Int {
        var n = 0
        for (chunk in systemIds.chunked(300)) {
            n += runCatching {
                context.contentResolver.delete(
                    Telephony.Sms.CONTENT_URI, "${Telephony.Sms._ID} IN (${chunk.joinToString(",")})", null
                )
            }.getOrDefault(0)
        }
        return n
    }
}
