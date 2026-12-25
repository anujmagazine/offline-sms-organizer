package org.newsms.organizer

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.newsms.organizer.data.EventStore
import org.newsms.organizer.data.LocalDb
import org.newsms.organizer.data.MessageStore
import org.newsms.organizer.data.MoneyStore
import org.newsms.organizer.data.Prefs
import org.newsms.organizer.notify.BillReminders
import org.newsms.organizer.notify.EventReminders
import org.newsms.organizer.notify.Notifier
import org.newsms.organizer.sms.Sync

class NewSmsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        Notifier.createChannels(this)
        // Read new bank messages for the Money screen in the background.
        Graph.scope.launch(Dispatchers.IO) {
            runCatching { Graph.money.indexNew() }
            runCatching { EventReminders.update(this@NewSmsApp) }
            runCatching { Graph.archiveOldOtps() }
            runCatching { org.newsms.organizer.sms.MmsDownloader.retryAll(this@NewSmsApp) }
            runCatching { org.newsms.organizer.sms.SmsActions.failStuckSending(this@NewSmsApp) }
            // Copies of attachments made to show them in another app shouldn't stay around.
            runCatching {
                val yesterday = System.currentTimeMillis() - 86_400_000L
                java.io.File(cacheDir, "shared").listFiles()?.filter { it.lastModified() < yesterday }?.forEach { it.delete() }
                org.newsms.organizer.sms.MmsDownloader.cleanUp(this@NewSmsApp, yesterday)
            }
        }
        // Pick up messages written to the phone's SMS database by other apps while we're running.
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                // As the default SMS app, only this app writes messages, and it has already copied them. Re-reading them
                // in the background would only use battery; opening the app checks again anyway.
                if (Graph.inForeground || !org.newsms.organizer.sms.DefaultSms.isDefault(this@NewSmsApp)) Graph.requestSync()
            }
        }
        // Not every phone allows this. Without it, new messages are still picked up as they arrive and when the app opens.
        for (uri in listOf(Telephony.Sms.CONTENT_URI, Telephony.Mms.CONTENT_URI))
            runCatching { contentResolver.registerContentObserver(uri, true, observer) }
    }
}

/** App-wide singletons. */
object Graph {
    lateinit var app: Context; private set
    lateinit var store: MessageStore; private set
    lateinit var prefs: Prefs; private set
    lateinit var money: MoneyStore; private set
    lateinit var events: EventStore; private set
    lateinit var backupKey: org.newsms.organizer.data.BackupKey; private set
    /**
     * Background work. An unexpected error is logged by type only (never message text) instead of
     * crashing the app, so one odd message can't stop the next ones from arriving.
     */
    val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
            android.util.Log.w("Graph", "Background task failed: ${e.javaClass.name}")
        }
    )

    /** Bumped when the app comes to the foreground, so screens re-check permissions and default-app status. */
    val resumeTick = MutableStateFlow(0)

    /** True while the app is on screen. */
    @Volatile var inForeground = false

    private var syncJob: Job? = null

    fun init(context: Context) {
        app = context.applicationContext
        val db = LocalDb(app)
        store = MessageStore(db) { org.newsms.organizer.sms.ContactNames.name(app, it) != null }
        money = MoneyStore(db)
        events = EventStore(db)
        prefs = Prefs(app)
        backupKey = org.newsms.organizer.data.BackupKey(app)
        org.newsms.organizer.ui.Glass.load()
    }

    fun hasPermission(permission: String) =
        ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED

    fun canReadSms() = hasPermission(Manifest.permission.READ_SMS)

    /** Archives old OTPs if you turned that on. Only hides them in this app; nothing is deleted. */
    fun archiveOldOtps(): Int {
        val days = prefs.otpArchiveDays
        if (days <= 0) return 0
        val n = store.archiveOldOtps(System.currentTimeMillis() - days * 86_400_000L)
        if (n > 0) store.notifyChanged()
        return n
    }

    /** Copies new phone messages into the app, shortly after changes settle. */
    fun requestSync() {
        if (!prefs.onboardingDone || !canReadSms()) return
        syncJob?.cancel()
        syncJob = scope.launch {
            delay(1500)
            runCatching { Sync.fromPhone(app, full = false) }
        }
    }
}
