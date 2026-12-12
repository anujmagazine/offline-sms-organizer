package org.newsms.organizer.sms

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.newsms.organizer.Graph
import org.newsms.organizer.data.InsertResult
import org.newsms.organizer.data.Source

data class ImportSummary(
    val read: Int = 0,
    val result: InsertResult = InsertResult.EMPTY,
    val errors: Int = 0,
    val skippedMms: Int = 0,
    val skippedOther: Int = 0,
    val failure: String? = null,
) {
    fun describe(): String = buildString {
        if (failure != null) append("Stopped early: $failure\n")
        append("Messages read: $read\n")
        append("Added: ${result.inserted}\n")
        append("Already in the app (skipped): ${result.duplicates}\n")
        if (result.previouslyDeleted > 0) append("Deleted earlier by you (skipped): ${result.previouslyDeleted}\n")
        if (skippedMms > 0) append("Picture/group messages (MMS, not supported yet): $skippedMms\n")
        if (skippedOther > 0) append("Drafts or incomplete entries skipped: $skippedOther\n")
        append("Errors: $errors")
    }
}

/** Copies messages from the phone's SMS database into the app. Never changes the phone's messages. */
object Sync {
    private val mutex = Mutex()

    suspend fun fromPhone(
        context: Context,
        full: Boolean,
        progress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ImportSummary = mutex.withLock {
        withContext(Dispatchers.IO) {
            if (!Graph.canReadSms()) return@withContext ImportSummary(failure = "SMS permission not granted")
            val store = Graph.store
            val prefs = Graph.prefs
            val after = if (full) 0L else prefs.lastSyncedSystemId
            val total = PhoneSms.count(context, after)
            val rules = store.rules()
            var read = 0
            var result = InsertResult.EMPTY
            var maxId = prefs.lastSyncedSystemId
            progress(0, total)
            val errors = PhoneSms.read(context, after) { batch ->
                result += store.insertAll(batch.map { store.buildMsg(it, Source.PHONE, rules[org.newsms.organizer.core.Address.threadKey(it.address)]) })
                read += batch.size
                maxId = maxOf(maxId, batch.maxOf { it.systemId ?: 0L })
                prefs.lastSyncedSystemId = maxId
                progress(read, total)
                if (read % 5000 < batch.size) store.notifyChanged()
            }
            store.notifyChanged()
            ImportSummary(read = read, result = result, errors = errors, skippedOther = (total - read - errors).coerceAtLeast(0))
        }
    }
}
