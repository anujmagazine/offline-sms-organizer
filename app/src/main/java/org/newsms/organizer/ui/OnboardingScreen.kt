package org.newsms.organizer.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.newsms.organizer.Graph
import org.newsms.organizer.sms.ContactNames
import org.newsms.organizer.sms.Sync

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    val tick by Graph.resumeTick.collectAsState()
    val op by Ops.state.collectAsState()
    val canRead = remember(tick, step) { Graph.canReadSms() }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        Graph.resumeTick.value++
        ContactNames.clear()
        if (Graph.canReadSms()) step = 2
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        when (step) {
            0 -> {
                Text("Offline SMS Organizer", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("A private SMS app that keeps everything on your phone.", style = MaterialTheme.typography.titleMedium)
                Bullet("Your existing messages are copied in safely. Nothing on the phone is changed or deleted.")
                Bullet("Messages are sorted into Personal, Transactions, OTP, Promotions and Spam.")
                Bullet("OTP codes can be copied with one tap.")
                Bullet("No internet access, no accounts, no ads.")
                Bullet("Your current SMS app keeps working until you choose to switch.")
                Button(onClick = { step = if (canRead) 2 else 1 }) { Text("Get started") }
            }
            1 -> {
                Text("Permissions", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Bullet("SMS: to read, organize and (later) send and receive your messages.")
                Bullet("Contacts: to show names instead of numbers.")
                Bullet("Phone: to tell your SIM cards apart.")
                Bullet("Notifications: for new messages and OTPs.")
                Text("All of this stays on the phone.", style = MaterialTheme.typography.bodyMedium)
                Button(onClick = { permissions.launch(OnboardingPermissions) }) { Text("Allow") }
                if (!canRead) RestrictedSettingsHelp()
            }
            else -> {
                Text("Copy your messages", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(
                    "This copies every SMS from the phone's storage (including those shown in Microsoft SMS Organizer) into this app. " +
                        "It only reads; nothing on the phone is changed. Large histories can take a minute or two.",
                )
                val current = op
                if (current != null) OpCard(current, showDismiss = false)
                if (current == null) {
                    Button(onClick = {
                        Ops.run("Copying messages from phone") { p -> Sync.fromPhone(context, full = true, progress = p).describe() }
                    }) { Text("Copy my messages") }
                    TextButton(onClick = { Graph.prefs.onboardingDone = true; onDone() }) { Text("Skip for now") }
                } else if (!current.running) {
                    Button(onClick = { Ops.dismiss(); Graph.prefs.onboardingDone = true; onDone() }) { Text("Open my messages") }
                }
            }
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Text("•  $text", style = MaterialTheme.typography.bodyLarge)
}
