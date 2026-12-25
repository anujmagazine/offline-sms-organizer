package org.newsms.organizer.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.newsms.organizer.Graph
import org.newsms.organizer.R
import org.newsms.organizer.core.Address
import org.newsms.organizer.core.Category
import org.newsms.organizer.core.MoneyBill
import org.newsms.organizer.core.MoneyMath
import org.newsms.organizer.core.OtpGuard
import org.newsms.organizer.sms.ContactNames
import org.newsms.organizer.sms.SmsActions
import org.newsms.organizer.ui.MainActivity

object Notifier {
    private const val CH_OTP = "otp"
    private const val CH_PERSONAL = "personal"
    private const val CH_TRANSACTIONS = "transactions"
    private const val CH_PROMOTIONS = "promotions"
    private const val CH_GENERAL = "general"
    private const val CH_BILLS = "bills"
    private const val ID_BILL = 2
    private const val CH_EVENTS = "events"
    private const val ID_EVENT = 3
    const val KEY_REPLY = "reply_text"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(CH_OTP, "OTP codes", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "One-time passwords, with a Copy button"
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                },
                NotificationChannel(CH_PERSONAL, "Personal messages", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CH_TRANSACTIONS, "Transactions & updates", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CH_PROMOTIONS, "Promotions", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CH_GENERAL, "App alerts", NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(CH_BILLS, "Bill reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Bills due within 3 days"
                },
                NotificationChannel(CH_EVENTS, "Trip and appointment reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                    description = "Trains, flights, buses and appointments from your SMS"
                },
            )
        )
    }

    private fun notificationId(threadKey: String) = threadKey.hashCode()

    /** Incoming-message notifications are posted with the conversation key as tag, so they can be found later. */
    private const val ID_INCOMING = 1

    /** Conversations that currently have a new-message notification showing. */
    fun activeThreadKeys(context: Context): List<String> =
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.id == ID_INCOMING && it.tag != null }
            .map { it.tag }

    private fun openThreadIntent(context: Context, threadKey: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .setAction("open_thread")
            .setData(Uri.parse("newsms://thread/${Uri.encode(threadKey)}"))
            .putExtra(MainActivity.EXTRA_THREAD, threadKey)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private fun actionIntent(context: Context, action: String, threadKey: String, mutable: Boolean = false, extra: (Intent) -> Unit = {}): PendingIntent {
        val intent = Intent(context, NotificationActionReceiver::class.java)
            .setAction(action)
            .setData(Uri.parse("newsms://$action/${Uri.encode(threadKey)}"))
            .putExtra("thread_key", threadKey)
        extra(intent)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (mutable) PendingIntent.FLAG_MUTABLE else PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }

    @SuppressLint("MissingPermission")
    private fun post(context: Context, id: Int, builder: NotificationCompat.Builder, tag: String? = null) {
        if (!Graph.hasPermission(Manifest.permission.POST_NOTIFICATIONS)) return
        NotificationManagerCompat.from(context).notify(tag, id, builder.build())
    }

    /** Notification for unread messages in one conversation. */
    fun showIncoming(context: Context, threadKey: String) {
        val msgs = Graph.store.unreadIncoming(threadKey)
        val latest = msgs.lastOrNull() ?: return
        val name = ContactNames.display(context, latest.address)
        val channel = when (latest.category) {
            Category.OTP -> CH_OTP
            Category.PERSONAL -> CH_PERSONAL
            Category.TRANSACTIONS -> CH_TRANSACTIONS
            Category.PROMOTIONS -> CH_PROMOTIONS
            Category.SPAM -> return
        }
        val scam = org.newsms.organizer.core.ScamCheck.check(latest.address, latest.body, latest.incoming)
        val onCall = latest.otp != null && org.newsms.organizer.sms.CallState.onCall(context)
        val scamTitle = when {
            scam?.level == org.newsms.organizer.core.ScamCheck.Level.DANGER -> "⚠ Looks like a scam · $name"
            scam != null -> "⚠ Be careful · $name"
            else -> null
        }
        val title = OtpGuard.title(latest.otp, name, onCall, scamTitle)
        fun line(m: org.newsms.organizer.data.Msg) =
            (m.sender?.let { ContactNames.display(context, it) + ": " } ?: "") + m.displayText
        val text = OtpGuard.lead(latest.otp, onCall) +
            (if (msgs.size > 1) msgs.joinToString("\n") { line(it) } else line(latest)) +
            OtpGuard.note(latest.otp) +
            (scam?.let { "\n\n⚠ " + it.reasons.first() } ?: "")
        val b = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle(title)
            .setContentText(OtpGuard.collapsedText(latest.otp, onCall) ?: line(latest))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setSubText(OtpGuard.subText(latest.otp, onCall))
            .setWhen(latest.date)
            .setShowWhen(true)
            .setNumber(Graph.store.unreadIncoming(threadKey, limit = 999).size)
            .setBadgeIconType(NotificationCompat.BADGE_ICON_SMALL)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(if (channel == CH_PROMOTIONS) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openThreadIntent(context, threadKey))
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, channel)
                    .setSmallIcon(R.drawable.ic_stat_message)
                    .setContentTitle(if (latest.otp != null) "OTP received" else "New message")
                    .build()
            )

        latest.otp?.let { otp ->
            b.addAction(0, "Copy $otp", actionIntent(context, ACTION_COPY_OTP, threadKey) { it.putExtra("otp", otp) })
        }
        if (Address.canReply(latest.address) && org.newsms.organizer.sms.DefaultSms.isDefault(context)) {
            val remoteInput = RemoteInput.Builder(KEY_REPLY).setLabel("Reply").build()
            b.addAction(
                NotificationCompat.Action.Builder(0, "Reply", actionIntent(context, ACTION_REPLY, threadKey, mutable = true) {
                    it.putExtra("address", latest.address)
                }).addRemoteInput(remoteInput).setAllowGeneratedReplies(false).build()
            )
        }
        b.addAction(0, "Mark read", actionIntent(context, ACTION_MARK_READ, threadKey))
        post(context, ID_INCOMING, b, tag = threadKey)
    }

    fun showBillReminder(context: Context, bill: MoneyBill, todayEpochDay: Long) {
        val from = ContactNames.display(context, bill.address)
        val amount = bill.amountPaise?.let { MoneyMath.format(it) }
        val open = PendingIntent.getActivity(
            context, 1,
            Intent(context, MainActivity::class.java).setAction("open_money").putExtra(MainActivity.EXTRA_OPEN_MONEY, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val paid = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, NotificationActionReceiver::class.java).setAction(ACTION_BILL_PAID)
                .setData(Uri.parse("newsms://bill/${bill.messageId}")).putExtra("message_id", bill.messageId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(context, CH_BILLS)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle("${bill.billType} bill ${MoneyMath.dueText(bill.dueEpochDay, todayEpochDay)}")
            .setContentText(listOfNotNull(amount, from).joinToString(" · "))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0, "Mark paid", paid)
        post(context, ID_BILL, b, tag = "bill:${bill.messageId}")
    }

    fun cancelBill(context: Context, messageId: Long) {
        NotificationManagerCompat.from(context).cancel("bill:$messageId", ID_BILL)
    }

    fun showEventReminder(context: Context, e: org.newsms.organizer.core.UpcomingEvent, todayEpochDay: Long) {
        val open = PendingIntent.getActivity(
            context, 3,
            Intent(context, MainActivity::class.java).setAction("open_upcoming").putExtra(MainActivity.EXTRA_OPEN_UPCOMING, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val detail = listOfNotNull(e.title, e.seats).joinToString(" · ") +
            if (e.check) "\n⚠ A later SMS mentions a change. Check the message." else ""
        val b = NotificationCompat.Builder(context, CH_EVENTS)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle("${e.kind.label}: ${org.newsms.organizer.core.EventMath.whenText(e, todayEpochDay)}")
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(0, "Open message", openThreadIntent(context, e.threadKey))
        post(context, ID_EVENT, b, tag = "event:${e.key}")
    }

    fun cancelEvent(context: Context, key: String) {
        NotificationManagerCompat.from(context).cancel("event:$key", ID_EVENT)
    }

    fun showSendFailed(context: Context, threadKey: String, address: String) {
        val b = NotificationCompat.Builder(context, CH_GENERAL)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle("Message not sent")
            .setContentText("To ${ContactNames.display(context, address)}. Open the conversation to retry.")
            .setContentIntent(openThreadIntent(context, threadKey))
            .setAutoCancel(true)
        post(context, notificationId("failed:$threadKey"), b)
    }

    /** The weekly backup keeps failing: say so, instead of letting someone believe they have backups. */
    fun showBackupFailed(context: Context) {
        val open = PendingIntent.getActivity(
            context, 2, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(context, CH_GENERAL)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle("Weekly backup didn't work")
            .setContentText("Open Settings › Backup & restore and choose the backup folder again.")
            .setContentIntent(open)
            .setAutoCancel(true)
        post(context, 7002, b)
    }

    /** A picture message could not be downloaded after several tries. */
    fun showMmsFailed(context: Context, sender: String?) {
        val who = sender?.let { ContactNames.display(context, it) } ?: "someone"
        val b = NotificationCompat.Builder(context, CH_GENERAL)
            .setSmallIcon(R.drawable.ic_stat_message)
            .setContentTitle("Couldn't download a picture message")
            .setContentText("From $who. Check mobile data is on, then ask them to send it again.")
            .setStyle(NotificationCompat.BigTextStyle().bigText(
                "A picture or group message from $who couldn't be downloaded after several tries. " +
                    "Picture messages need mobile data (they don't download over Wi-Fi only). " +
                    "Turn mobile data on and ask them to send it again."
            ))
            .setAutoCancel(true)
        post(context, 7001, b)
    }

    fun cancel(context: Context, threadKey: String) {
        NotificationManagerCompat.from(context).cancel(threadKey, ID_INCOMING)
    }

    fun copyOtp(context: Context, otp: String) = copy(context, "OTP", otp, sensitive = true, "OTP copied")

    fun copyText(context: Context, text: String, sensitive: Boolean) = copy(context, "Message", text, sensitive, "Copied")

    private fun copy(context: Context, label: String, text: String, sensitive: Boolean, done: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText(label, text).apply {
            // Hide the code from clipboard previews (Android 13+).
            if (sensitive) description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        cm.setPrimaryClip(clip)
        Toast.makeText(context, done, Toast.LENGTH_SHORT).show()
    }

    const val ACTION_COPY_OTP = "copy_otp"
    const val ACTION_REPLY = "reply"
    const val ACTION_MARK_READ = "mark_read"
    const val ACTION_BILL_PAID = "bill_paid"
}

class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Notifier.ACTION_BILL_PAID) {
            val id = intent.getLongExtra("message_id", -1)
            if (id < 0) return
            val pending = goAsync()
            Graph.scope.launch(Dispatchers.IO) {
                try {
                    Graph.money.markPaid(id)
                    Notifier.cancelBill(context, id)
                    Graph.store.notifyChanged()
                } finally {
                    pending.finish()
                }
            }
            return
        }
        val threadKey = intent.getStringExtra("thread_key") ?: return
        when (intent.action) {
            Notifier.ACTION_COPY_OTP -> {
                intent.getStringExtra("otp")?.let { Notifier.copyOtp(context, it) }
                markRead(context, threadKey)
            }
            Notifier.ACTION_MARK_READ -> markRead(context, threadKey)
            Notifier.ACTION_REPLY -> {
                val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifier.KEY_REPLY)?.toString()
                val address = intent.getStringExtra("address")
                if (text.isNullOrBlank() || address == null) return
                val pending = goAsync()
                Graph.scope.launch(Dispatchers.IO) {
                    try {
                        // Reply from the SIM that received the message.
                        val sim = Graph.store.lastReceivedSim(threadKey) ?: Graph.prefs.preferredSubId
                        if (SmsActions.send(context, address, text, sim) >= 0) SmsActions.markThreadRead(context, threadKey)
                        else {
                            Notifier.showIncoming(context, threadKey) // stops the "sending" spinner
                            Notifier.showSendFailed(context, threadKey, address)
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    private fun markRead(context: Context, threadKey: String) {
        val pending = goAsync()
        Graph.scope.launch(Dispatchers.IO) {
            try {
                SmsActions.markThreadRead(context, threadKey)
            } finally {
                pending.finish()
            }
        }
    }
}
