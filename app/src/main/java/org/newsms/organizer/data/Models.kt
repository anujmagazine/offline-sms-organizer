package org.newsms.organizer.data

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
) {
    val incoming: Boolean get() = type == SmsType.INBOX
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
)

data class InsertResult(val inserted: Int, val duplicates: Int, val previouslyDeleted: Int) {
    operator fun plus(o: InsertResult) =
        InsertResult(inserted + o.inserted, duplicates + o.duplicates, previouslyDeleted + o.previouslyDeleted)

    companion object {
        val EMPTY = InsertResult(0, 0, 0)
    }
}

data class StoreCounts(val total: Int, val fromPhone: Int, val fromBackupFiles: Int, val live: Int)
