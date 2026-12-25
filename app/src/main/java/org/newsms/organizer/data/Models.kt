package org.newsms.organizer.data

import org.newsms.organizer.core.Address
import org.newsms.organizer.core.Category

/** Android's SMS "type" values (Telephony.TextBasedSmsColumns.TYPE). */
object SmsType {
    const val INBOX = 1
    const val SENT = 2
    const val DRAFT = 3
    const val OUTBOX = 4
    const val FAILED = 5
    const val QUEUED = 6
}

/** Where a message in this app's database came from. */
object Source {
    const val PHONE = 1      // Read from the phone's SMS database
    const val BACKUP_FILE = 2 // Imported from an XML backup file
    const val LIVE = 3       // Received or sent by this app as the default SMS app
}

data class Msg(
    val id: Long = 0,
    val systemId: Long?,
    val address: String,
    val threadKey: String,
    val body: String,
    val date: Long,
    val dateSent: Long,
    val type: Int,
    val read: Boolean,
    val subId: Int,
    val category: Category,
    val otp: String?,
    val source: Int,
    /** Picture/group message: its id in the phone's MMS storage. Null for SMS. */
    val mmsId: Long? = null,
    /** Attachment content types, comma-separated, e.g. "image/jpeg,video/mp4". */
    val attachments: String? = null,
    /** Who sent it, for incoming group messages (address holds all participants). */
    val sender: String? = null,
) {
    val incoming: Boolean get() = type == SmsType.INBOX
    val isGroup: Boolean get() = Attachments.isGroupAddress(address)
    /** Text to show in lists and notifications: the body, or a label like "📷 Photo". */
    val displayText: String get() = Attachments.displayText(body, attachments)
}

object Attachments {
    /** Several people. Every part must be a number or email: a sender name with a comma in it must not pass as a group. */
    fun isGroupAddress(address: String): Boolean =
        ',' in address && address.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            .let { parts -> parts.size > 1 && parts.all { Address.canReply(it) || '@' in it } }

    fun label(types: String?): String? {
        val list = types?.split(',')?.map { it.trim().lowercase() }?.filter { it.isNotEmpty() }.orEmpty()
        if (list.isEmpty()) return null
        val first = list.first()
        val one = when {
            first.startsWith("image/") -> "📷 Photo"
            first.startsWith("video/") -> "🎥 Video"
            first.startsWith("audio/") -> "🎵 Audio"
            first.contains("vcard") -> "👤 Contact"
            else -> "📎 Attachment"
        }
        return if (list.size > 1) "$one +${list.size - 1}" else one
    }

    fun displayText(body: String, types: String?): String {
        val label = label(types)
        return when {
            label == null -> body
            body.isBlank() -> label
            else -> "$label · $body"
        }
    }
}

data class Conversation(
    val threadKey: String,
    val address: String,
    val snippet: String,
    val date: Long,
    val type: Int,
    val category: Category,
    val otp: String?,
    val unread: Int,
    val count: Int,
    val attachments: String? = null,
)

/** A message as read from the phone or a backup file, before it is categorized. */
data class RawSms(
    val systemId: Long?,
    val address: String,
    val body: String,
    val date: Long,
    val dateSent: Long,
    val type: Int,
    val read: Boolean,
    val subId: Int,
    val mmsId: Long? = null,
    val attachments: String? = null,
    val sender: String? = null,
    /** Set for group messages ("g:<phone thread id>"); otherwise worked out from the address. */
    val threadKey: String? = null,
)

data class InsertResult(val inserted: Int, val duplicates: Int, val previouslyDeleted: Int) {
    operator fun plus(o: InsertResult) =
        InsertResult(inserted + o.inserted, duplicates + o.duplicates, previouslyDeleted + o.previouslyDeleted)

    companion object {
        val EMPTY = InsertResult(0, 0, 0)
    }
}

/** A picture message the carrier announced, and where its download stands. */
data class MmsPending(
    val location: String,
    val txId: String?,
    val sender: String?,
    val subId: Int,
    val received: Long,
    val attempts: Int,
    val state: Int,
) {
    companion object {
        const val WAITING = 0
        const val DOWNLOADING = 1
        const val FAILED = 2
        const val DONE = 3
    }
}

/** One SMS in the phone's storage. The id alone isn't enough: Android can reuse it after a deletion. */
data class PhoneRef(val systemId: Long, val date: Long)

data class StoreCounts(val total: Int, val fromPhone: Int, val fromBackupFiles: Int, val live: Int)
