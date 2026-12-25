package org.newsms.organizer.sms

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.newsms.organizer.Graph
import org.newsms.organizer.core.Category
import org.newsms.organizer.core.MmsPdu
import org.newsms.organizer.data.MmsPending
import org.newsms.organizer.notify.MmsRetry
import org.newsms.organizer.notify.Notifier
import java.io.File

/**
 * Receiving picture and group messages (MMS) as the default SMS app.
 *
 * The carrier first sends a short notice (WAP push) saying where the message is. We then ask Android's own
 * MMS service to download it over the carrier's MMS connection: this app has no internet permission and
 * never connects anywhere itself. The downloaded message is saved into the phone's MMS storage, like any
 * SMS app does, and shown here.
 *
 * Logs never contain message content, numbers or links.
 */
object MmsDownloader {
    private const val TAG = "MmsDownloader"
    const val ACTION_DOWNLOADED = "org.newsms.organizer.MMS_DOWNLOADED"
    private const val ACTION_ACK_SENT = "org.newsms.organizer.MMS_ACK_SENT"

    /** Handles the carrier's notice. Called from the WAP push receiver (default SMS app only). */
    fun onWapPush(context: Context, intent: Intent) {
        val data = intent.getByteArrayExtra("data") ?: return
        val subId = intent.getIntExtra(SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX, intent.getIntExtra("subscription", -1))
        val headers = try {
            MmsPdu.parse(data).headers
        } catch (e: MmsPduException) {
            Log.w(TAG, "Unreadable MMS notice (${data.size} bytes)")
            return
        }
        if (headers.messageType != MmsPdu.TYPE_NOTIFICATION_IND) return // delivery reports etc.: ignored for now
        val location = headers.contentLocation ?: return
        // Carriers only ever use web addresses. Never hand the phone's MMS service anything else.
        if (!location.startsWith("http://", true) && !location.startsWith("https://", true)) return
        val store = Graph.store
        val existing = store.pendingMms(location)
        if (existing?.state == MmsPending.DONE || existing?.state == MmsPending.DOWNLOADING) return // carrier re-sent the notice
        val pending = MmsPending(
            location, headers.transactionId, headers.from, subId, System.currentTimeMillis(),
            attempts = existing?.attempts ?: 0, state = MmsPending.WAITING,
        )
        store.savePendingMms(pending)
        start(context, pending)
    }

    /** Asks Android's MMS service to download one message. */
    fun start(context: Context, p: MmsPending) {
        val store = Graph.store
        store.updatePendingMms(p.location, p.attempts + 1, MmsPending.DOWNLOADING)
        try {
            val file = fileFor(context, p.location)
            file.delete()
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            val done = Intent(ACTION_DOWNLOADED).setClass(context, MmsDownloadedReceiver::class.java)
                .putExtra("location", p.location)
            val pi = PendingIntent.getBroadcast(
                context, p.location.hashCode(), done, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            Sims.smsManager(context, p.subId).downloadMultimediaMessage(context, p.location, uri, null, pi)
        } catch (e: Exception) {
            Log.w(TAG, "Could not start MMS download: ${e.javaClass.simpleName}")
            store.updatePendingMms(p.location, p.attempts + 1, MmsPending.FAILED)
            if (p.attempts + 1 >= 5) Notifier.showMmsFailed(context, p.sender) else MmsRetry.schedule(context, p.attempts + 1)
        }
    }

    /** Called with Android's result. Runs off the main thread. */
    fun onDownloaded(context: Context, location: String, resultCode: Int) {
        val store = Graph.store
        val p = store.pendingMms(location) ?: return
        val file = fileFor(context, location)
        try {
            if (resultCode != Activity.RESULT_OK || !file.exists() || file.length() == 0L) {
                Log.w(TAG, "MMS download failed, result $resultCode")
                return fail(context, p)
            }
            val pdu = try {
                MmsPdu.parse(file.readBytes())
            } catch (e: MmsPduException) {
                Log.w(TAG, "Downloaded MMS unreadable (${file.length()} bytes)")
                return fail(context, p)
            }
            // The carrier can answer with an error (expired, or try later) instead of the message.
            if (pdu.headers.messageType != MmsPdu.TYPE_RETRIEVE_CONF || pdu.headers.isError) return fail(context, p)
            val mmsId = PhoneMms.saveRetrieved(context, pdu, location, p.txId, p.subId)
            if (mmsId == null) {
                Log.w(TAG, "Could not save MMS to the phone's storage")
                return fail(context, p)
            }
            store.updatePendingMms(location, p.attempts, MmsPending.DONE)
            p.txId?.let { acknowledge(context, it, p.subId) }
            // Copy it into this app's list, then notify.
            kotlinx.coroutines.runBlocking { Sync.fromPhone(context, full = false) }
            val msg = store.messageByMmsId(mmsId)
            if (msg != null && msg.category != Category.SPAM) Notifier.showIncoming(context, msg.threadKey)
        } finally {
            file.delete()
        }
    }

    private fun fail(context: Context, p: MmsPending) {
        val attempts = Graph.store.pendingMms(p.location)?.attempts ?: (p.attempts + 1)
        Graph.store.updatePendingMms(p.location, attempts, MmsPending.FAILED)
        if (attempts >= 5) Notifier.showMmsFailed(context, p.sender)
        else MmsRetry.schedule(context, attempts)
    }

    /** Tries failed or stuck downloads again (at most 5 tries per message, within 7 days). */
    fun retryAll(context: Context) {
        if (!DefaultSms.isDefault(context)) return
        Graph.store.retryableMms().forEach { start(context, it) }
    }

    /** Tells the carrier we have the message, so it stops sending the notice again. */
    private fun acknowledge(context: Context, txId: String, subId: Int) {
        runCatching {
            val file = File(dir(context), "ack-${System.nanoTime()}.pdu")
            file.writeBytes(MmsPdu.notifyRespInd(txId))
            val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
            val sent = Intent(ACTION_ACK_SENT).setClass(context, MmsDownloadedReceiver::class.java).putExtra("file", file.name)
            val pi = PendingIntent.getBroadcast(context, file.name.hashCode(), sent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            Sims.smsManager(context, subId).sendMultimediaMessage(context, uri, null, null, pi)
        }.onFailure { Log.w(TAG, "Could not acknowledge MMS: ${it.javaClass.simpleName}") }
    }

    internal fun onAckSent(context: Context, fileName: String?) {
        fileName?.let { File(dir(context), it).delete() }
    }

    /** Removes leftovers of downloads that never finished. */
    fun cleanUp(context: Context, before: Long) {
        dir(context).listFiles()?.filter { it.lastModified() < before }?.forEach { it.delete() }
    }

    private fun dir(context: Context) = File(context.cacheDir, "mms").apply { mkdirs() }

    private fun fileFor(context: Context, location: String) =
        File(dir(context), "dl-" + Integer.toHexString(location.hashCode()) + "-" + location.length + ".pdu")
}

private typealias MmsPduException = org.newsms.organizer.core.MmsPduException

class MmsDownloadedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val code = resultCode
        val pending = goAsync()
        Graph.scope.launch(Dispatchers.IO) {
            try {
                when (intent.action) {
                    MmsDownloader.ACTION_DOWNLOADED ->
                        intent.getStringExtra("location")?.let { MmsDownloader.onDownloaded(context, it, code) }
                    else -> MmsDownloader.onAckSent(context, intent.getStringExtra("file"))
                }
            } finally {
                pending.finish()
            }
        }
    }
}
