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
import androidx.compose.foundation.layout.Column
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
}

class NavModel : ViewModel() {
    val stack = mutableStateListOf<Screen>()
    val current: Screen get() = stack.lastOrNull() ?: Screen.Home

    fun push(s: Screen) { stack.add(s) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun replace(s: Screen) { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex); stack.add(s) }
    fun reset(s: Screen) { stack.clear(); stack.add(s) }
}

class MainActivity : FragmentActivity() {
    private val nav: NavModel by viewModels()
    private var locked by mutableStateOf(false)
    private var backgroundedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ScreenGuard.apply(this)
        if (nav.stack.isEmpty()) nav.reset(if (Graph.prefs.onboardingDone) Screen.Home else Screen.Onboarding)
        // Lock on a fresh start, and also when Android re-creates the screen after killing the app
        // in the background (savedInstanceState is then non-null but nobody has unlocked yet).
        locked = Graph.prefs.appLock && !unlockedInThisProcess
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            AppTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    if (locked) LockScreen { authenticate() } else AppRoot(nav)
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
        if (Graph.prefs.appLock && backgroundedAt > 0 && SystemClock.elapsedRealtime() - backgroundedAt > 30_000) {
            locked = true
            unlockedInThisProcess = false
        }
    }

    override fun onResume() {
        super.onResume()
        ScreenGuard.apply(this)
        Graph.resumeTick.value++
        Graph.requestSync()
    }

    override fun onStop() {
        super.onStop()
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null || !Graph.prefs.onboardingDone) return
        if (intent.getBooleanExtra(EXTRA_OPEN_MONEY, false)) {
            nav.reset(Screen.Home)
            nav.push(Screen.Money)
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
                val body = intent.getStringExtra("sms_body") ?: intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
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

        /** Reset whenever the app process starts, so a re-created screen can't skip the lock. */
        private var unlockedInThisProcess = false
    }
}

@Composable
fun AppRoot(nav: NavModel) {
    BackHandler(enabled = nav.stack.size > 1) { nav.pop() }
    when (val s = nav.current) {
        Screen.Onboarding -> OnboardingScreen(onDone = { nav.reset(Screen.Home) })
        Screen.Home -> HomeScreen(nav)
        is Screen.Thread -> ThreadScreen(nav, s.threadKey)
        Screen.Search -> SearchScreen(nav)
        is Screen.NewMessage -> NewMessageScreen(nav, s.address, s.body)
        Screen.Settings -> SettingsScreen(nav)
        Screen.Blocked -> BlockedScreen(nav)
        Screen.Money -> MoneyScreen(nav)
        Screen.ArchivedOtps -> ArchivedOtpsScreen(nav)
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
    }

    fun apply(context: android.content.Context) {
        var c = context
        while (c is android.content.ContextWrapper) {
            if (c is android.app.Activity) { apply(c); return }
            c = c.baseContext
        }
    }
}
