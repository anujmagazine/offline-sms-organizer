package org.newsms.organizer.sms

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.newsms.organizer.Graph
import org.newsms.organizer.data.InsertResult
import org.newsms.organizer.data.Source
import org.newsms.organizer.notify.Notifier

data class ImportSummary(
    val read: Int = 0,
    val result: InsertResult = InsertResult.EMPTY,
    val errors: Int = 0,
    val skippedMms: Int = 0,
    val skippedOther: Int = 0,
    val failure: String? = null,
) {
    fun describe(): String = buildString {
        if (failure != null && read == 0 && result.inserted == 0) return "Couldn't import: $failure."
        if (failure != null) append("Stopped early: $failure\n")
        append("Messages read: $read\n")
        append("Added: ${result.inserted}\n")
        append("Already in the app (skipped): ${result.duplicates}\n")
        if (result.previouslyDeleted > 0) append("Deleted earlier by you (skipped): ${result.previouslyDeleted}\n")
        if (skippedMms > 0) append("Picture/group messages (not stored in backup files): $skippedMms\n")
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
            // If Android had to replace a damaged database, copy everything again instead of only what's new.
            val all = full || store.isBlank()
            val after = if (all) 0L else prefs.lastSyncedSystemId
            val localMaxBefore = store.maxId()
            // Also re-check messages dated since a day before the last sync: Android can reuse a deleted
            // message's id, so ids alone would miss a new message. Ones already copied are skipped.
            val startedAt = System.currentTimeMillis()
            val since = if (all) Long.MAX_VALUE else (prefs.lastSyncAt.takeIf { it > 0 } ?: startedAt).coerceAtMost(startedAt) - 86_400_000L
            val smsTotal = PhoneSms.count(context, after, since)
            val mmsAfter = if (all) 0L else prefs.lastSyncedMmsId
            val total = smsTotal + PhoneMms.count(context, mmsAfter)
            val rules = store.rules()
            var read = 0
            var result = InsertResult.EMPTY
            var maxId = prefs.lastSyncedSystemId
            progress(0, total)
            val errors = PhoneSms.read(context, after, since) { batch ->
                // Sorting a message and checking it for scams is the costly part, so skip the ones already copied.
                val fresh = if (all) batch else store.notCopied(batch)
                result += InsertResult(0, batch.size - fresh.size, 0)
                result += store.insertAll(fresh.map { store.buildMsg(it, Source.PHONE, rules[org.newsms.organizer.core.Address.threadKey(it.address)]) })
                read += batch.size
                maxId = maxOf(maxId, batch.maxOf { it.systemId ?: 0L })
                prefs.lastSyncedSystemId = maxId
                progress(read, total)
                if (read % 5000 < batch.size) store.notifyChanged()
            }
            val smsRead = read
            prefs.lastSyncAt = startedAt
            // Picture and group messages (MMS). Attachments stay in the phone's MMS storage.
            var mmsMax = prefs.lastSyncedMmsId
            val mmsErrors = PhoneMms.read(context, mmsAfter) { batch ->
                result += store.insertAll(batch.map { store.buildMsg(it, Source.PHONE, rules[it.threadKey ?: org.newsms.organizer.core.Address.threadKey(it.address)]) })
                read += batch.size
                mmsMax = maxOf(mmsMax, batch.maxOf { it.mmsId ?: 0L })
                prefs.lastSyncedMmsId = mmsMax
                progress(read, total)
            }
            // Nothing new: no need to redraw lists or work out reminders again.
            val changed = full || result.inserted > 0
            if (changed) store.notifyChanged()
            if (!full) runCatching { previewNotifications(context, localMaxBefore) }
            if (changed) runCatching { org.newsms.organizer.notify.EventReminders.update(context.applicationContext) }
            runCatching { Graph.archiveOldOtps() }
            ImportSummary(read = read, result = result, errors = errors + mmsErrors, skippedOther = (smsTotal - smsRead - errors).coerceAtLeast(0))
        }
    }

    /**
     * While another app is the default SMS app, that app owns the phone's notifications.
     * If the user asked for it, also show ours (with the unread badge), and clear ours once
     * the message has been read in the other app.
     */
    private fun previewNotifications(context: Context, localMaxBefore: Long) {
        if (!Graph.prefs.onboardingDone || DefaultSms.isDefault(context)) return
        val store = Graph.store
        // Messages read in the default app count as read here too, or the unread numbers would only ever grow.
        if (store.markRead(PhoneSms.nowRead(context, store.unreadRefs())) > 0) {
            Notifier.activeThreadKeys(context).filter { store.unreadIncoming(it, limit = 1).isEmpty() }.forEach { Notifier.cancel(context, it) }
            store.notifyChanged()
        }
        if (!Graph.prefs.notifyWhenNotDefault) return
        // Only recent messages: never flood notifications after a long gap.
        val since = System.currentTimeMillis() - 30 * 60_000L
        store.newUnreadThreads(localMaxBefore, since).takeLast(8).forEach { Notifier.showIncoming(context, it) }
    }
}
