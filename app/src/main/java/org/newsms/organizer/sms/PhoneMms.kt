package org.newsms.organizer.sms

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.Telephony
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import org.newsms.organizer.Graph
import org.newsms.organizer.core.Address
import org.newsms.organizer.core.MmsPdu
import org.newsms.organizer.data.PhoneRef
import org.newsms.organizer.data.RawSms
import org.newsms.organizer.data.SmsType

/** One part of a picture message, as stored in the phone's MMS storage. */
data class MmsPart(val id: Long, val contentType: String, val name: String?, val text: String?) {
    val uri: Uri get() = Uri.parse("content://mms/part/$id")
    val isText get() = contentType.equals("text/plain", true)
    val isSmil get() = contentType.equals("application/smil", true)
}

/**
 * Access to the phone's own MMS storage (Android's Telephony provider).
 * Attachments stay there; this app only keeps references to them.
 */
object PhoneMms {
    private const val ADDR_FROM = 137
    private const val ADDR_TO = 151
    private const val ADDR_CC = 130
    private const val ADDR_BCC = 129
    private const val MAX_TEXT = 20_000
    private const val M_TYPE_SEND_REQ = 128
    private const val M_TYPE_RETRIEVE_CONF = 132

    private val where = "${Telephony.Mms._ID} > ? AND ${Telephony.Mms.MESSAGE_BOX} IN (1, 2) AND " +
        "${Telephony.Mms.MESSAGE_TYPE} IN ($M_TYPE_SEND_REQ, $M_TYPE_RETRIEVE_CONF)"

    fun count(context: Context, afterId: Long = 0): Int = runCatching {
        context.contentResolver.query(Telephony.Mms.CONTENT_URI, arrayOf(Telephony.Mms._ID), where, arrayOf(afterId.toString()), null)
            ?.use { it.count } ?: 0
    }.getOrDefault(0)

    /** Reads picture/group messages with id > [afterId], oldest first, in batches. Read-only. Returns how many failed. */
    fun read(context: Context, afterId: Long, batchSize: Int = 100, onBatch: (List<RawSms>) -> Unit): Int {
        val projection = arrayOf(
            Telephony.Mms._ID, Telephony.Mms.THREAD_ID, Telephony.Mms.DATE, Telephony.Mms.DATE_SENT,
            Telephony.Mms.MESSAGE_BOX, Telephony.Mms.READ, Telephony.Mms.SUBJECT, Telephony.Mms.SUBJECT_CHARSET,
            Telephony.Mms.SUBSCRIPTION_ID,
        )
        val cursor = try {
            context.contentResolver.query(Telephony.Mms.CONTENT_URI, projection, where, arrayOf(afterId.toString()), "${Telephony.Mms._ID} ASC")
        } catch (e: SecurityException) {
            throw e
        } catch (e: RuntimeException) { // no sub_id column on this phone
            context.contentResolver.query(
                Telephony.Mms.CONTENT_URI, projection.copyOf(projection.size - 1).requireNoNulls(), where,
                arrayOf(afterId.toString()), "${Telephony.Mms._ID} ASC"
            )
        } ?: return 0
        val own = ownNumbers(context)
        var errors = 0
        cursor.use { c ->
            val iSub = c.getColumnIndex(Telephony.Mms.SUBSCRIPTION_ID)
            val batch = ArrayList<RawSms>(batchSize)
            while (c.moveToNext()) {
                try {
                    val id = c.getLong(0)
                    toRaw(
                        context, id, threadId = c.getLong(1), date = c.getLong(2), dateSent = c.getLong(3),
                        box = c.getInt(4), read = c.getInt(5) == 1, subject = c.getString(6),
                        subId = if (iSub >= 0 && !c.isNull(iSub)) c.getInt(iSub) else -1, own = own,
                    )?.let { batch += it }
                } catch (e: Exception) {
                    errors++
                }
                if (batch.size >= batchSize) { onBatch(ArrayList(batch)); batch.clear() }
            }
            if (batch.isNotEmpty()) onBatch(batch)
        }
        return errors
    }

    /** Dates in MMS storage are seconds; a few phones store milliseconds. */
    private fun millis(v: Long) = if (v in 1..99_999_999_999L) v * 1000 else v

    private fun toRaw(
        context: Context, id: Long, threadId: Long, date: Long, dateSent: Long, box: Int, read: Boolean,
        subject: String?, subId: Int, own: Set<String>,
    ): RawSms? {
        val addrs = addresses(context, id)
        val incoming = box == Telephony.Mms.MESSAGE_BOX_INBOX
        val from = addrs.firstOrNull { it.second == ADDR_FROM }?.first
        val recipients = addrs.filter { it.second in setOf(ADDR_TO, ADDR_CC, ADDR_BCC) }.map { it.first }
        val parts = parts(context, id)
        val text = parts.filter { it.isText }.mapNotNull { it.text }.joinToString("\n").trim()
        val subj = subject?.trim()?.takeIf { it.isNotEmpty() && !it.equals("NoSubject", true) && it != text }
        // A picture message can carry a book's worth of text, enough to freeze the list. All of it stays on the phone.
        val body = listOfNotNull(subj, text.ifEmpty { null }).joinToString("\n").let { if (it.length > MAX_TEXT) it.take(MAX_TEXT) + "…" else it }
        val attachments = parts.filter { !it.isText && !it.isSmil }.joinToString(",") { it.contentType.lowercase() }.ifEmpty { null }

        val people = if (incoming) listOfNotNull(from) + recipients else recipients
        val participants = distinctPeople(people.filter { Address.threadKey(it) !in own })
        val isGroup = recipients.size > 1 && participants.size > 1
        val address = when {
            isGroup -> participants.joinToString(", ")
            incoming -> from ?: "Unknown sender" // withheld: still show the message
            else -> participants.firstOrNull() ?: recipients.firstOrNull() ?: return null
        }
        return RawSms(
            systemId = null,
            address = address,
            body = body,
            date = millis(date),
            dateSent = millis(dateSent),
            type = if (incoming) SmsType.INBOX else SmsType.SENT,
            read = read,
            subId = subId,
            mmsId = id,
            attachments = attachments,
            sender = if (isGroup && incoming) from else null,
            threadKey = if (isGroup) "g:$threadId" else null,
        )
    }

    private fun distinctPeople(list: List<String>): List<String> {
        val seen = HashSet<String>()
        return list.filter { it.isNotBlank() && seen.add(Address.threadKey(it)) }
    }

    private fun addresses(context: Context, id: Long): List<Pair<String, Int>> =
        context.contentResolver.query(
            Uri.parse("content://mms/$id/addr"), arrayOf(Telephony.Mms.Addr.ADDRESS, Telephony.Mms.Addr.TYPE), null, null, null
        )?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val a = c.getString(0)?.let { MmsPdu.cleanAddress(it) } ?: continue
                    if (a.isEmpty() || a == "insert-address-token") continue
                    add(a to c.getInt(1))
                }
            }
        }.orEmpty()

    /** Parts of a picture message, in order. Text parts include their text. */
    fun parts(context: Context, mmsId: Long): List<MmsPart> =
        context.contentResolver.query(
            Uri.parse("content://mms/$mmsId/part"),
            arrayOf(Telephony.Mms.Part._ID, Telephony.Mms.Part.CONTENT_TYPE, Telephony.Mms.Part.NAME,
                Telephony.Mms.Part.FILENAME, Telephony.Mms.Part.CONTENT_LOCATION, Telephony.Mms.Part.TEXT, Telephony.Mms.Part._DATA),
            null, null, "${Telephony.Mms.Part.SEQ} ASC"
        )?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    val partId = c.getLong(0)
                    val type = c.getString(1) ?: "application/octet-stream"
                    val name = c.getString(2) ?: c.getString(3) ?: c.getString(4)
                    var text = c.getString(5)
                    if (type.equals("text/plain", true) && text == null && c.getString(6) != null) {
                        text = runCatching {
                            context.contentResolver.openInputStream(Uri.parse("content://mms/part/$partId"))
                                ?.use { String(it.readBytes(), Charsets.UTF_8) }
                        }.getOrNull()
                    }
                    add(MmsPart(partId, type, name, text))
                }
            }
        }.orEmpty()

    /** This phone's own numbers (as conversation keys), when the SIM reports them. Often empty in India. */
    @SuppressLint("MissingPermission", "HardwareIds")
    fun ownNumbers(context: Context): Set<String> = cachedOwn ?: runCatching {
        val out = HashSet<String>()
        val sm = context.getSystemService(SubscriptionManager::class.java)
        val tm = context.getSystemService(TelephonyManager::class.java)
        sm?.activeSubscriptionInfoList.orEmpty().forEach { info ->
            @Suppress("DEPRECATION") info.number?.takeIf { it.isNotBlank() }?.let { out += Address.threadKey(it) }
            runCatching { tm?.createForSubscriptionId(info.subscriptionId)?.line1Number }.getOrNull()
                ?.takeIf { it.isNotBlank() }?.let { out += Address.threadKey(it) }
        }
        out
    }.getOrDefault(emptySet()).also { if (it.isNotEmpty()) cachedOwn = it } // empty: maybe no permission yet

    @Volatile private var cachedOwn: Set<String>? = null

    fun markRead(context: Context, mmsIds: List<Long>) {
        for (chunk in mmsIds.chunked(300)) runCatching {
            context.contentResolver.update(
                Telephony.Mms.CONTENT_URI,
                ContentValues().apply { put(Telephony.Mms.READ, 1); put(Telephony.Mms.SEEN, 1) },
                "${Telephony.Mms._ID} IN (${chunk.joinToString(",")})", null
            )
        }
    }

    /** Like SMS, each one must match on date as well as id, so a different message is never deleted by mistake. */
    fun delete(context: Context, refs: List<PhoneRef>) {
        for (chunk in refs.chunked(100)) runCatching {
            context.contentResolver.delete(Telephony.Mms.CONTENT_URI, deleteSelection(chunk), null)
        }
    }

    internal fun deleteSelection(refs: List<PhoneRef>): String =
        refs.joinToString(" OR ") { "(${Telephony.Mms._ID} = ${it.systemId} AND ${Telephony.Mms.DATE} IN (${it.date / 1000}, ${it.date}))" }

    /**
     * Saves a downloaded picture message into the phone's MMS storage (default SMS app only).
     * Returns its MMS id, or null if it could not be saved.
     */
    fun saveRetrieved(context: Context, pdu: MmsPdu.Pdu, location: String, txId: String?, subId: Int): Long? {
        val h = pdu.headers
        val resolver = context.contentResolver
        val own = ownNumbers(context)
        val from = h.from
        val others = (h.to + h.cc).filter { Address.threadKey(it) !in own }
        val recipients = distinctPeople(listOfNotNull(from) + if (h.to.size + h.cc.size > 1) others else emptyList())
        val threadId = runCatching { Telephony.Threads.getOrCreateThreadId(context, recipients.toSet().ifEmpty { setOf(from ?: "unknown") }) }
            .getOrNull() ?: return null
        val nowSec = System.currentTimeMillis() / 1000
        val values = ContentValues().apply {
            put(Telephony.Mms.THREAD_ID, threadId)
            put(Telephony.Mms.DATE, nowSec)
            put(Telephony.Mms.DATE_SENT, h.date ?: nowSec)
            put(Telephony.Mms.MESSAGE_BOX, Telephony.Mms.MESSAGE_BOX_INBOX)
            put(Telephony.Mms.READ, 0)
            put(Telephony.Mms.SEEN, 0)
            put(Telephony.Mms.MESSAGE_TYPE, M_TYPE_RETRIEVE_CONF)
            put(Telephony.Mms.MMS_VERSION, h.version and 0x7F)
            put(Telephony.Mms.CONTENT_TYPE, h.contentType ?: "application/vnd.wap.multipart.related")
            put(Telephony.Mms.CONTENT_LOCATION, location)
            h.messageId?.let { put(Telephony.Mms.MESSAGE_ID, it) }
            (txId ?: h.transactionId)?.let { put(Telephony.Mms.TRANSACTION_ID, it) }
            h.subject?.let { put(Telephony.Mms.SUBJECT, it); put(Telephony.Mms.SUBJECT_CHARSET, 106) }
            put(Telephony.Mms.TEXT_ONLY, if (pdu.parts.all { it.isText || it.isSmil }) 1 else 0)
            if (subId >= 0) put(Telephony.Mms.SUBSCRIPTION_ID, subId)
        }
        val msgUri = resolver.insert(Telephony.Mms.Inbox.CONTENT_URI, values) ?: return null
        val id = msgUri.lastPathSegment?.toLongOrNull() ?: return null
        try {
            pdu.parts.forEachIndexed { seq, part ->
                val pv = ContentValues().apply {
                    put(Telephony.Mms.Part.MSG_ID, id)
                    put(Telephony.Mms.Part.SEQ, if (part.isSmil) -1 else seq)
                    put(Telephony.Mms.Part.CONTENT_TYPE, part.contentType)
                    part.contentId?.let { put(Telephony.Mms.Part.CONTENT_ID, "<$it>") }
                    part.contentLocation?.let { put(Telephony.Mms.Part.CONTENT_LOCATION, it) }
                    part.name?.let { put(Telephony.Mms.Part.NAME, it) }
                    if (part.isText || part.isSmil) {
                        put(Telephony.Mms.Part.CHARSET, 106)
                        put(Telephony.Mms.Part.TEXT, part.text())
                    } else part.charset?.let { put(Telephony.Mms.Part.CHARSET, it) }
                }
                val partUri = resolver.insert(Uri.parse("content://mms/$id/part"), pv) ?: error("part not saved")
                if (!part.isText && !part.isSmil) {
                    resolver.openOutputStream(partUri)?.use { it.write(part.data) } ?: error("part data not saved")
                }
            }
            fun addr(a: String, type: Int) = resolver.insert(Uri.parse("content://mms/$id/addr"), ContentValues().apply {
                put(Telephony.Mms.Addr.MSG_ID, id)
                put(Telephony.Mms.Addr.ADDRESS, a)
                put(Telephony.Mms.Addr.TYPE, type)
                put(Telephony.Mms.Addr.CHARSET, 106)
            })
            addr(from ?: "insert-address-token", ADDR_FROM)
            h.to.forEach { addr(it, ADDR_TO) }
            h.cc.forEach { addr(it, ADDR_CC) }
        } catch (e: Exception) {
            resolver.delete(msgUri, null, null) // don't leave a half-saved message
            return null
        }
        return id
    }
}
