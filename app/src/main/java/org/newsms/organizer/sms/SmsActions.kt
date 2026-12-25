package org.newsms.organizer.sms

import android.app.Activity
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.provider.Telephony
import android.telephony.SubscriptionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.newsms.organizer.Graph
import org.newsms.organizer.core.Address
import org.newsms.organizer.core.Category
import org.newsms.organizer.data.Msg
import org.newsms.organizer.data.RawSms
import org.newsms.organizer.data.SmsType
import org.newsms.organizer.data.Source
import org.newsms.organizer.notify.Notifier

/** Everything that changes messages. Writes to the phone's SMS database only when this is the default SMS app. */
object SmsActions {

    /** Sends an SMS. Returns the new message id in the app, or -1 if sending was not possible. */
    suspend fun send(context: Context, address: String, body: String, subId: Int): Long = withContext(Dispatchers.IO) {
        if (!DefaultSms.isDefault(context) || body.isBlank() || !Address.canReply(address)) return@withContext -1L
        val now = System.currentTimeMillis()
        val systemId = PhoneSms.insertOutbox(context, address, body, now, subId)
        val store = Graph.store
        val msg = store.buildMsg(
            RawSms(systemId, address, body, now, now, SmsType.OUTBOX, true, subId),
            Source.LIVE, store.rule(Address.threadKey(address))
        )
        val localId = store.insertOne(msg)
        store.notifyChanged()
        try {
            val manager = Sims.smsManager(context, subId)
            val parts = manager.divideMessage(body)
            val sentIntents = ArrayList(parts.indices.map { i ->
                val intent = Intent(context, SendStatusReceiver::class.java)
                    .setData(Uri.parse("newsms://sent/$localId/$i"))
                    .putExtra("local_id", localId)
                    .putExtra("system_id", systemId ?: -1L)
                    .putExtra("part", i)
                    .putExtra("parts", parts.size)
                PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            })
            if (parts.size <= 1) manager.sendTextMessage(address, null, body, sentIntents[0], null)
            else manager.sendMultipartTextMessage(address, null, parts, sentIntents, null)
        } catch (e: Exception) {
            markFailed(context, localId, systemId)
        }
        localId
    }

    suspend fun retry(context: Context, failed: Msg): Long {
        // Only remove the failed copy when a new one can actually be sent; otherwise it would just vanish.
        if (!DefaultSms.isDefault(context) || failed.body.isBlank() || !Address.canReply(failed.address)) return -1L
        deleteMessages(context, listOf(failed.id))
        return send(context, failed.address, failed.body, failed.subId)
    }

    fun markFailed(context: Context, localId: Long, systemId: Long?) {
        Graph.store.updateType(localId, SmsType.FAILED)
        if (systemId != null && systemId >= 0) PhoneSms.setType(context, systemId, SmsType.FAILED)
        Graph.store.notifyChanged()
    }

    /** After a restart, a message that was being sent never gets its result. Say it wasn't sent, instead of "Sending…" forever. */
    fun failStuckSending(context: Context) {
        val refs = Graph.store.failStuckSending(System.currentTimeMillis() - 60 * 60_000L)
        if (DefaultSms.isDefault(context)) refs.forEach { PhoneSms.setType(context, it.systemId, SmsType.FAILED, it.date) }
    }

    suspend fun markThreadRead(context: Context, threadKey: String) = withContext(Dispatchers.IO) {
        val mmsIds = Graph.store.unreadMmsIds(threadKey)
        val systemIds = Graph.store.markThreadRead(threadKey)
        if (DefaultSms.isDefault(context)) {
            if (systemIds.isNotEmpty()) PhoneSms.markRead(context, systemIds)
            if (mmsIds.isNotEmpty()) PhoneMms.markRead(context, mmsIds)
        }
        Notifier.cancel(context, threadKey)
        Graph.store.notifyChanged()
    }

    /** Deletes from the app, and from the phone too when this is the default SMS app. */
    suspend fun deleteMessages(context: Context, ids: List<Long>) = withContext(Dispatchers.IO) {
        val mmsRefs = Graph.store.mmsRefsFor(ids)
        val systemIds = Graph.store.deleteMessages(ids)
        if (DefaultSms.isDefault(context)) {
            PhoneSms.delete(context, systemIds)
            PhoneMms.delete(context, mmsRefs)
        }
        Graph.store.notifyChanged()
    }

    suspend fun deleteThread(context: Context, threadKey: String) = withContext(Dispatchers.IO) {
        val mmsRefs = Graph.store.mmsRefsForThread(threadKey)
        val systemIds = Graph.store.deleteThread(threadKey)
        if (DefaultSms.isDefault(context)) {
            PhoneSms.delete(context, systemIds)
            PhoneMms.delete(context, mmsRefs)
        }
        Notifier.cancel(context, threadKey)
        Graph.store.notifyChanged()
    }

    suspend fun setCategory(threadKey: String, category: Category) = withContext(Dispatchers.IO) {
        Graph.store.setThreadCategory(threadKey, category)
        Graph.store.notifyChanged()
    }

    suspend fun setBlocked(threadKey: String, blocked: Boolean) = withContext(Dispatchers.IO) {
        Graph.store.setBlocked(threadKey, blocked)
        Graph.store.notifyChanged()
    }

    /** Handles a new incoming SMS when this is the default SMS app. */
    fun handleIncoming(context: Context, intent: Intent) {
        val parts = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        val subId = intent.getIntExtra(
            SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, intent.getIntExtra("subscription", -1)
        )
        val store = Graph.store
        parts.filterNotNull().groupBy { it.displayOriginatingAddress ?: it.originatingAddress ?: "" }
            .forEach { (address, pieces) ->
                if (address.isBlank()) return@forEach
                val body = pieces.joinToString("") { it.displayMessageBody ?: it.messageBody ?: "" }
                val now = System.currentTimeMillis()
                val dateSent = pieces.first().timestampMillis
                val systemId = PhoneSms.insertInbox(context, address, body, now, dateSent, subId)
                val msg = store.buildMsg(
                    RawSms(systemId, address, body, now, dateSent, SmsType.INBOX, false, subId),
                    Source.LIVE, store.rule(Address.threadKey(address))
                )
                store.insertOne(msg)
                store.notifyChanged()
                if (msg.category != Category.SPAM) Notifier.showIncoming(context, msg.threadKey)
            }
        runCatching { org.newsms.organizer.notify.EventReminders.update(context.applicationContext) }
        runCatching { Graph.archiveOldOtps() }
    }
}

/** New SMS for the default SMS app. */
class SmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val pending = goAsync()
        Graph.scope.launch(Dispatchers.IO) {
            try {
                SmsActions.handleIncoming(context, intent)
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * New SMS while another app is the default: copy it in once that app has saved it,
 * and notify if the user wants notifications in this mode.
 */
class SmsReceivedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (DefaultSms.isDefault(context)) return
        if (!Graph.prefs.onboardingDone || !Graph.canReadSms()) return
        val pending = goAsync()
        Graph.scope.launch(Dispatchers.IO) {
            try {
                // Give the default app a moment to write the message to the phone's database.
                kotlinx.coroutines.delay(2500)
                val added = runCatching { Sync.fromPhone(context, full = false).result.inserted }.getOrDefault(0)
                if (added == 0) { // a slower phone may not have saved it yet
                    kotlinx.coroutines.delay(4000)
                    runCatching { Sync.fromPhone(context, full = false) }
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** The carrier says a picture or group message is waiting: download it (default SMS app only). */
class MmsWapPushReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION || !DefaultSms.isDefault(context)) return
        val pending = goAsync()
        Graph.scope.launch(Dispatchers.IO) {
            try { MmsDownloader.onWapPush(context, intent) } finally { pending.finish() }
        }
    }
}

/** Result of sending each part of an SMS. */
class SendStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val localId = intent.getLongExtra("local_id", -1)
        val systemId = intent.getLongExtra("system_id", -1).takeIf { it >= 0 }
        val part = intent.getIntExtra("part", 0)
        val parts = intent.getIntExtra("parts", 1)
        val ok = resultCode == Activity.RESULT_OK
        val pending = goAsync()
        Graph.scope.launch(Dispatchers.IO) {
            try {
                val store = Graph.store
                val current = store.message(localId)
                if (!ok) {
                    SmsActions.markFailed(context, localId, systemId)
                    current?.let { Notifier.showSendFailed(context, it.threadKey, it.address) }
                } else if (part == parts - 1 && current?.type == SmsType.OUTBOX) {
                    store.updateType(localId, SmsType.SENT)
                    if (systemId != null) PhoneSms.setType(context, systemId, SmsType.SENT)
                    store.notifyChanged()
                }
            } finally {
                pending.finish()
            }
        }
    }
}

/** "Reply with a message" when declining a phone call. */
class HeadlessSmsSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "android.intent.action.RESPOND_VIA_MESSAGE") {
            val text = intent.getStringExtra(Intent.EXTRA_TEXT)
            val recipients = intent.data?.schemeSpecificPart?.split(',', ';')?.map { it.trim() }?.filter { it.isNotEmpty() }
            if (!text.isNullOrBlank() && !recipients.isNullOrEmpty()) {
                Graph.scope.launch {
                    recipients.forEach { SmsActions.send(applicationContext, it, text, Graph.prefs.preferredSubId) }
                    stopSelf(startId)
                }
                return START_NOT_STICKY
            }
        }
        stopSelf(startId)
        return START_NOT_STICKY
    }
}
