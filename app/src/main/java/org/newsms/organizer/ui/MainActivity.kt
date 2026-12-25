package org.newsms.organizer.ui

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import org.newsms.organizer.Graph

sealed class Screen {
    data object Onboarding : Screen()
    data object Home : Screen()
    data class Thread(val threadKey: String) : Screen()
    data object Search : Screen()
    data class NewMessage(val address: String = "", val body: String = "") : Screen()
    data object Settings : Screen()
    data object Blocked : Screen()
    data object Money : Screen()
    data object ArchivedOtps : Screen()
    data object Upcoming : Screen()
    data object YearInSms : Screen()
}

class NavModel : ViewModel() {
    /** One opened screen. The id keeps each one's own state apart, even two of the same kind. */
    data class Entry(val id: Long, val screen: Screen)

    val stack = mutableStateListOf<Entry>()
    val current: Entry get() = stack.lastOrNull() ?: Entry(HOME_ID, Screen.Home)

    /** The last list shown in each Home tab, so coming back lands on the same place. */
    val lists = HashMap<org.newsms.organizer.core.Category?, List<org.newsms.organizer.data.Conversation>>()

    // Never repeats, also not after Android restarts the app, so old text can't turn up in a new message.
    private var nextId = System.nanoTime()
    private fun entry(s: Screen) = Entry(if (s == Screen.Home) HOME_ID else nextId++, s)

    fun push(s: Screen) { stack.add(entry(s)) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun replace(s: Screen) { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex); stack.add(entry(s)) }
    fun reset(s: Screen) { stack.clear(); stack.add(entry(s)) }

    private companion object { const val HOME_ID = 0L }
}

class MainActivity : FragmentActivity() {
    private val nav: NavModel by viewModels()
    private var locked by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ScreenGuard.apply(this)
        if (nav.stack.isEmpty()) nav.reset(if (Graph.prefs.onboardingDone) Screen.Home else Screen.Onboarding)
        // Lock on a fresh start, and also when Android re-creates the screen after killing the app
        // in the background (savedInstanceState is then non-null but nobody has unlocked yet).
        lockIfAway()
        locked = Graph.prefs.appLock && !unlockedInThisProcess
        // Reopening from Recents repeats the old intent; don't start the same message again.
        val fromRecents = intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (savedInstanceState == null && !fromRecents) handleIntent(intent)
        setContent {
            AppTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    // Outside the lock, so a half-written message is still there after unlocking.
                    val saved = rememberSaveableStateHolder()
                    // Sideways, keep clear of the camera cutout.
                    Box(Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
                        if (locked) LockScreen { authenticate() } else saved.SaveableStateProvider("app") { AppRoot(nav) }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        lockIfAway()
        if (Graph.prefs.appLock && !unlockedInThisProcess) locked = true
        Graph.inForeground = true
        // Kept by Android across restarts, so it's enough to make sure of it when the app is opened.
        if (Graph.prefs.billReminders) org.newsms.organizer.notify.BillReminders.schedule(applicationContext)
    }

    /** Asks for the lock again after more than 30 seconds away. */
    private fun lockIfAway() {
        if (backgroundedAt > 0 && SystemClock.elapsedRealtime() - backgroundedAt > 30_000) unlockedInThisProcess = false
        backgroundedAt = 0L
    }

    override fun onResume() {
        super.onResume()
        ScreenGuard.apply(this)
        org.newsms.organizer.sms.ContactNames.clear()
        Graph.resumeTick.value++
        Graph.requestSync()
    }

    override fun onStop() {
        super.onStop()
        Graph.inForeground = false
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    /** Any app can start this screen, so odd or broken contents must not crash it. */
    private fun handleIntent(intent: Intent?) {
        runCatching { openFrom(intent) }
    }

    private fun openFrom(intent: Intent?) {
        if (intent == null || !Graph.prefs.onboardingDone) return
        if (intent.getBooleanExtra(EXTRA_OPEN_MONEY, false)) {
            nav.reset(Screen.Home)
            nav.push(Screen.Money)
            return
        }
        if (intent.getBooleanExtra(EXTRA_OPEN_UPCOMING, false)) {
            nav.reset(Screen.Home)
            nav.push(Screen.Upcoming)
            return
        }
        intent.getStringExtra(EXTRA_THREAD)?.let {
            nav.reset(Screen.Home)
            nav.push(Screen.Thread(it))
            return
        }
        when (intent.action) {
            Intent.ACTION_SENDTO, Intent.ACTION_SEND, Intent.ACTION_VIEW -> {
                val scheme = intent.data?.scheme
                val address = if (scheme in listOf("sms", "smsto", "mms", "mmsto"))
                    intent.data?.schemeSpecificPart?.substringBefore('?')?.trim().orEmpty() else ""
                // Links like "sms:12345?body=START" carry the text in the link itself.
                val linkBody = if (address.isNotEmpty()) intent.data?.encodedSchemeSpecificPart?.substringAfter('?', "")
                    ?.split('&')?.firstOrNull { it.startsWith("body=", true) }?.substringAfter('=')?.let { android.net.Uri.decode(it) } else null
                val body = intent.getStringExtra("sms_body") ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() ?: linkBody.orEmpty()
                if (address.isNotEmpty() || body.isNotEmpty()) nav.push(Screen.NewMessage(address, body))
            }
        }
    }

    fun authenticate() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                locked = false
                unlockedInThisProcess = true
            }

            override fun onAuthenticationError(code: Int, message: CharSequence) {
                // Say why (for example, the phone's screen lock was removed) instead of doing nothing.
                if (code != BiometricPrompt.ERROR_USER_CANCELED && code != BiometricPrompt.ERROR_NEGATIVE_BUTTON &&
                    code != BiometricPrompt.ERROR_CANCELED
                ) toast(message.toString())
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock Offline SMS Organizer")
            .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(info)
    }

    companion object {
        const val EXTRA_THREAD = "thread_key"
        const val EXTRA_OPEN_MONEY = "open_money"
        const val EXTRA_OPEN_UPCOMING = "open_upcoming"

        /**
         * When the app last left the screen. Kept for the whole process, not per screen: Android re-creates the
         * screen after a theme or language change, and that must not let it skip the lock.
         */
        private var backgroundedAt = 0L

        /** Reset whenever the app process starts, so a re-created screen can't skip the lock. */
        private var unlockedInThisProcess = false
    }
}

@Composable
fun AppRoot(nav: NavModel) {
    BackHandler(enabled = nav.stack.size > 1) { nav.pop() }
    val saved = rememberSaveableStateHolder()
    val open = nav.stack.map { it.id }
    val known = remember { HashSet<Long>() }
    LaunchedEffect(open) {
        (known - open.toSet()).forEach { saved.removeState(it) } // closed screens start fresh next time
        known.clear()
        known.addAll(open)
    }
    val entry = nav.current
    saved.SaveableStateProvider(entry.id) { ShowScreen(nav, entry.screen) }
}

@Composable
private fun ShowScreen(nav: NavModel, screen: Screen) {
    when (val s = screen) {
        Screen.Onboarding -> OnboardingScreen(onDone = { nav.reset(Screen.Home) })
        Screen.Home -> HomeScreen(nav)
        is Screen.Thread -> ThreadScreen(nav, s.threadKey)
        Screen.Search -> SearchScreen(nav)
        is Screen.NewMessage -> NewMessageScreen(nav, s.address, s.body)
        Screen.Settings -> SettingsScreen(nav)
        Screen.Blocked -> BlockedScreen(nav)
        Screen.Money -> MoneyScreen(nav)
        Screen.ArchivedOtps -> ArchivedOtpsScreen(nav)
        Screen.Upcoming -> UpcomingScreen(nav)
        Screen.YearInSms -> YearInSmsScreen(nav)
    }
}

@Composable
fun LockScreen(onUnlock: () -> Unit) {
    LaunchedEffect(Unit) { onUnlock() }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(48.dp))
        Text("Offline SMS Organizer is locked", style = MaterialTheme.typography.titleMedium)
        Button(onClick = onUnlock) { Text("Unlock") }
    }
}

/**
 * Optional protection against screen-sharing scams (AnyDesk, TeamViewer, "share your screen so I
 * can help"). With FLAG_SECURE Android shows the app as a black screen to screen sharing, screen
 * recording and screenshots, and hides it in the Recents preview.
 */
object ScreenGuard {
    fun apply(activity: android.app.Activity) {
        val flag = android.view.WindowManager.LayoutParams.FLAG_SECURE
        if (Graph.prefs.screenProtect) activity.window.addFlags(flag) else activity.window.clearFlags(flag)
        // With the app lock on, messages shouldn't be readable in the Recents preview either (Android 13 and newer).
        if (android.os.Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(!Graph.prefs.appLock)
    }

    fun apply(context: android.content.Context) {
        var c = context
        while (c is android.content.ContextWrapper) {
            if (c is android.app.Activity) { apply(c); return }
            c = c.baseContext
        }
    }
}
