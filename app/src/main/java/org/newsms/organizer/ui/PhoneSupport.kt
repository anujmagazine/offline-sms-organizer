package org.newsms.organizer.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import org.newsms.organizer.Graph
import org.newsms.organizer.sms.ContactNames
import org.newsms.organizer.sms.DefaultSms

/** Opens a phone screen that some makers leave out, saying so instead of crashing. */
fun Context.tryStart(intent: Intent, otherwise: String = "This phone doesn't have that settings screen"): Boolean = try {
    startActivity(intent)
    true
} catch (e: ActivityNotFoundException) {
    toast(otherwise)
    false
} catch (e: SecurityException) {
    toast(otherwise)
    false
}

/** Same for screens that return a result (file, folder and contact pickers). */
fun <T> ActivityResultLauncher<T>.tryLaunch(context: Context, input: T, otherwise: String) {
    try { launch(input) } catch (e: ActivityNotFoundException) { context.toast(otherwise) }
}

/** Asks Android to make this the default SMS app, and always leads somewhere if the phone doesn't show the question. */
@Composable
fun rememberMakeDefault(): () -> Unit {
    val context = LocalContext.current
    val askedAt = remember { longArrayOf(0L) }
    fun openSettings() {
        if (context.tryStart(DefaultSms.defaultAppsSettingsIntent(), "Open the phone's Settings › Apps › Default apps › SMS app"))
            context.toast("Tap SMS app, then choose Offline SMS Organizer")
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        Graph.resumeTick.value++
        // An answer faster than anyone can tap means Android didn't ask, for example after "Don't ask again".
        if (!DefaultSms.isDefault(context) && SystemClock.elapsedRealtime() - askedAt[0] < 700) openSettings()
    }
    return {
        val intent = DefaultSms.requestIntent(context)
        if (intent == null) context.toast("This device doesn't let apps handle SMS")
        else {
            askedAt[0] = SystemClock.elapsedRealtime()
            try { launcher.launch(intent) } catch (e: ActivityNotFoundException) { openSettings() }
        }
    }
}

/** A sender's name, looked up again when you come back to the app (you may have just saved the contact). */
@Composable
fun contactName(address: String): String {
    val context = LocalContext.current
    val tick by Graph.resumeTick.collectAsState()
    return remember(address, tick) { ContactNames.display(context, address) }
}
