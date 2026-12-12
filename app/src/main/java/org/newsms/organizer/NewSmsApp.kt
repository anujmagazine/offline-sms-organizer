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
import org.newsms.organizer.data.LocalDb
import org.newsms.organizer.data.MessageStore
import org.newsms.organizer.data.Prefs
import org.newsms.organizer.notify.Notifier
import org.newsms.organizer.sms.Sync

class NewSmsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
        Notifier.createChannels(this)
        // Pick up messages written to the phone's SMS database by other apps while we're running.
        contentResolver.registerContentObserver(
            Telephony.Sms.CONTENT_URI, true,
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) = Graph.requestSync()
            }
        )
    }
}

/** App-wide singletons. */
object Graph {
    lateinit var app: Context; private set
    lateinit var store: MessageStore; private set
    lateinit var prefs: Prefs; private set
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Bumped when the app comes to the foreground, so screens re-check permissions and default-app status. */
    val resumeTick = MutableStateFlow(0)

    private var syncJob: Job? = null

    fun init(context: Context) {
        app = context.applicationContext
        store = MessageStore(LocalDb(app))
        prefs = Prefs(app)
    }

    fun hasPermission(permission: String) =
        ContextCompat.checkSelfPermission(app, permission) == PackageManager.PERMISSION_GRANTED

    fun canReadSms() = hasPermission(Manifest.permission.READ_SMS)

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
