package org.newsms.organizer.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.FilterChip
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.newsms.organizer.BuildConfig
import org.newsms.organizer.Graph
import org.newsms.organizer.backup.Backup
import org.newsms.organizer.data.StoreCounts
import org.newsms.organizer.sms.ContactNames
import org.newsms.organizer.sms.DefaultSms
import org.newsms.organizer.sms.PhoneSms
import org.newsms.organizer.sms.Sync
import org.newsms.organizer.core.PhoneTips
import android.os.Build

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(nav: NavModel) {
    val context = LocalContext.current
    val tick by Graph.resumeTick.collectAsState()
    val op by Ops.state.collectAsState()
    val isDefault = remember(tick) { DefaultSms.isDefault(context) }
    val canRead = remember(tick) { Graph.canReadSms() }
    val counts by rememberQuery(initial = StoreCounts(0, 0, 0, 0)) { Graph.store.counts() }
    val phoneCount by produceState(-1, tick, op?.running) {
        value = if (canRead) withContext(Dispatchers.IO) { runCatching { PhoneSms.count(context) }.getOrDefault(-1) } else -1
    }
    // Compared message by message: equal totals could hide one that's missing.
    val missing by produceState<Int?>(null, tick, op?.running, counts.total) {
        value = if (canRead && op?.running != true) withContext(Dispatchers.IO) {
            runCatching { val have = Graph.store.systemIds(); PhoneSms.ids(context).count { it !in have } }.getOrNull()
        } else null
    }
    var backupFolder by remember { mutableStateOf(Graph.prefs.autoBackupFolder) }
    var protectedBackups by remember { mutableStateOf(Graph.backupKey.isSet) }
    var passwordDialog by remember { mutableStateOf<Boolean?>(null) } // false = set, true = change
    var confirmUnprotect by remember { mutableStateOf(false) }
    var passwordFor by remember { mutableStateOf<android.net.Uri?>(null) }
    var keepBackups by remember { mutableStateOf(Graph.prefs.backupKeep) }
    var appLock by remember { mutableStateOf(Graph.prefs.appLock) }
    var screenProtect by remember { mutableStateOf(Graph.prefs.screenProtect) }
    var notifyNotDefault by remember { mutableStateOf(Graph.prefs.notifyWhenNotDefault) }
    var eventReminders by remember { mutableStateOf(Graph.prefs.eventReminders) }
    var billReminders by remember { mutableStateOf(Graph.prefs.billReminders) }
    var otpDays by remember { mutableStateOf(Graph.prefs.otpArchiveDays) }
    var pendingOtpDays by remember { mutableStateOf<Int?>(null) }
    val archivedCount by rememberQuery(initial = 0) { Graph.store.archivedCount() }
    val scope = rememberCoroutineScope()
    var confirmRecategorize by remember { mutableStateOf(false) }

    val refresh: (Any?) -> Unit = { Graph.resumeTick.value++ }
    val makeDefault = rememberMakeDefault()
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh(null); ContactNames.clear() }
    val exportFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/xml")) { uri ->
        if (uri != null) Ops.run("Exporting backup") { p -> "Saved ${Backup.exportTo(context, uri, p)} messages to the backup file." }
    }
    val exportProtected = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Backup.PROTECTED_MIME)) { uri ->
        if (uri != null) Ops.run("Exporting backup") { p -> "Saved ${Backup.exportTo(context, uri, p)} messages to the password-protected backup file." }
    }
    val importFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val ask = runCatching { Backup.needsPassword(context, uri) }.getOrDefault(false)
            if (ask) passwordFor = uri
            else Ops.run("Importing backup file") { p -> Backup.importFrom(context, uri, null, p).describe() }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val kept = runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }.isSuccess
            if (!kept) {
                context.toast("The app can't keep using that folder. Choose one on the phone, such as Documents.")
                return@rememberLauncherForActivityResult
            }
            Graph.prefs.autoBackupFolder = uri.toString()
            backupFolder = uri.toString()
            Backup.scheduleWeekly(context)
            Ops.run("Backing up to folder") { _ ->
                val n = Backup.backupToFolder(context, uri)
                if (n == 0) "Weekly backups are on. No backup was made yet because the app has no messages; import them first."
                else "Saved $n messages. Weekly backups are on."
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Settings") },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            op?.let { OpCard(it) }

            Section("Default SMS app") {
                Text(
                    if (isDefault) "Offline SMS Organizer is your default SMS app. It sends and receives your messages."
                    else "Preview mode: your current SMS app still sends and receives. This app reads and organizes your messages.",
                )
                if (!isDefault) {
                    Button(onClick = { makeDefault() }) { Text("Make Offline SMS Organizer the default") }
                }
                Text(
                    "To switch back later: phone Settings › Apps › Choose default apps › SMS app. No messages are lost either way.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = { context.tryStart(DefaultSms.defaultAppsSettingsIntent()) }) { Text("Open default apps settings") }
            }

            Section("Messages on this phone") {
                if (!canRead) {
                    Text("SMS permission is off, so the app can't read your messages.")
                    Button(onClick = { permissions.launch(OnboardingPermissions) }) { Text("Allow permissions") }
                    RestrictedSettingsHelp()
                } else {
                    Text("In the phone's SMS storage: ${if (phoneCount >= 0) phoneCount else "…"}")
                    Text("Copied into this app from the phone: ${counts.fromPhone}")
                    Text("Imported from backup files: ${counts.fromBackupFiles}")
                    Text("Total in this app: ${counts.total}", fontWeight = FontWeight.SemiBold)
                    missing?.let { n ->
                        Text(
                            if (n == 0) "✓ Every SMS on the phone is in the app."
                            else "$n phone message${if (n == 1) " isn't" else "s aren't"} in the app. Tap Re-scan. If the number stays the same, " +
                                "they're exact duplicates or messages you deleted here.",
                            color = if (n == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = op?.running != true, onClick = {
                            Ops.run("Copying messages from phone") { p -> Sync.fromPhone(context, full = true, progress = p).describe() }
                        }) { Text("Re-scan phone") }
                    }
                    Text("Reading never changes or deletes anything on the phone. Duplicates are skipped.", style = MaterialTheme.typography.bodySmall)
                }
            }

            Section("Backup & restore") {
                Text(
                    if (protectedBackups) "Backups are password-protected (encrypted). Only this app can restore them, with your password."
                    else "Backups are XML files in the common \"SMS Backup & Restore\" format, so other SMS apps can restore them too. " +
                        "Anyone who gets the file can read it."
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Password-protect backups", fontWeight = FontWeight.Medium)
                        Text(
                            if (protectedBackups) "On · manual and weekly backups are encrypted" else "Off",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = protectedBackups, enabled = op?.running != true, onCheckedChange = { on ->
                        if (on) passwordDialog = false else confirmUnprotect = true
                    })
                }
                if (protectedBackups) TextButton(onClick = { passwordDialog = true }) { Text("Change backup password") }
                Button(enabled = op?.running != true, onClick = {
                    (if (protectedBackups) exportProtected else exportFile).tryLaunch(context, Backup.suggestedFileName(protectedBackups), NO_FILES_APP)
                }) { Text("Export backup now") }
                OutlinedButton(enabled = op?.running != true, onClick = { importFile.tryLaunch(context, arrayOf("text/xml", "application/xml", "*/*"), NO_FILES_APP) }) {
                    Text("Import a backup file")
                }
                Text(
                    "Importing adds messages to this app only and skips ones already here.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Weekly automatic backup", fontWeight = FontWeight.Medium)
                        Text(
                            if (backupFolder == null) "Off" else "On · saves a new file every week to the folder you chose",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = backupFolder != null, onCheckedChange = { on ->
                        if (on) pickFolder.tryLaunch(context, null, NO_FILES_APP) else {
                            Backup.cancelWeekly(context)
                            Graph.prefs.autoBackupFolder = null
                            backupFolder = null
                        }
                    })
                }
                if (backupFolder != null) {
                    Text("Keep in the folder", style = MaterialTheme.typography.bodyMedium)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(2, 4, 8, 0).forEach { n ->
                            FilterChip(
                                selected = keepBackups == n,
                                onClick = { keepBackups = n; Graph.prefs.backupKeep = n },
                                label = { Text(if (n == 0) "All" else "Last $n") },
                            )
                        }
                    }
                    Text(
                        if (keepBackups == 0) "Every weekly backup is kept."
                        else "After each backup, older backup files made by this app are deleted from that folder, keeping the newest $keepBackups. " +
                            "Other files in the folder are never touched.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                val last = Graph.prefs.lastBackupAt
                if (last > 0) Text("Last backup: ${fullTime(last)} (${Graph.prefs.lastBackupInfo})", style = MaterialTheme.typography.bodySmall)
                Text(
                    "Copy backup files to your PC or Google Drive yourself; the app never uploads anything.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Section("Notifications & reliability") {
                val notifOk = remember(tick) { Graph.hasPermission(Manifest.permission.POST_NOTIFICATIONS) }
                // Android stops showing its question after two refusals, and Android 12 has none: its settings page always works.
                fun openNotificationSettings() = context.tryStart(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
                val batteryOk = remember(tick) {
                    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
                }
                Text(if (notifOk) "✓ Notifications allowed" else "Notifications are off")
                if (!notifOk) Button(onClick = { openNotificationSettings() }) { Text("Allow notifications") }
                Text(if (batteryOk) "✓ Battery optimization is off for this app" else "Battery optimization may delay OTP notifications")
                if (!batteryOk) {
                    Button(onClick = {
                        context.tryStart(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
                            "Open App info › Battery and choose Unrestricted",
                        )
                    }) { Text("Allow running in background") }
                }
                PhoneTips.background(Build.MANUFACTURER)?.let { tip ->
                    Text(tip + " " + PhoneTips.NAMES_VARY, style = MaterialTheme.typography.bodySmall)
                    if (!Build.MANUFACTURER.equals("samsung", true)) OutlinedButton(onClick = {
                        context.tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                    }) { Text("Open App info") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Notify even when not the default SMS app", fontWeight = FontWeight.Medium)
                        Text(
                            "Shows new messages and the unread count on the app icon. " +
                                "Your default SMS app may notify too.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = notifyNotDefault, onCheckedChange = { notifyNotDefault = it; Graph.prefs.notifyWhenNotDefault = it })
                }
                Text(
                    PhoneTips.badge(Build.MANUFACTURER),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = { openNotificationSettings() }) { Text("Notification categories") }
            }

            Section("Upcoming") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Trip and appointment reminders", fontWeight = FontWeight.Medium)
                        Text(
                            "For trains, flights, buses and appointments in your SMS: around 7 pm the evening before, and about 3 hours before " +
                                "(not between 10 pm and 6 am). If the SMS has no time, around 8 am on the day.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = eventReminders, onCheckedChange = {
                        eventReminders = it
                        Graph.prefs.eventReminders = it
                        scope.launch(Dispatchers.IO) { org.newsms.organizer.notify.EventReminders.update(context.applicationContext) }
                    })
                }
                OutlinedButton(onClick = { nav.push(Screen.Upcoming) }) { Text("Open Upcoming") }
            }

            Section("Money") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Bill reminders", fontWeight = FontWeight.Medium)
                        Text(
                            "Reminds you around 9 am when a bill from your SMS is due within 3 days, and again on the due day.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = billReminders, onCheckedChange = {
                        billReminders = it
                        Graph.prefs.billReminders = it
                        if (it) org.newsms.organizer.notify.BillReminders.schedule(context)
                        else org.newsms.organizer.notify.BillReminders.cancel(context)
                    })
                }
                OutlinedButton(onClick = { nav.push(Screen.Money) }) { Text("Open spending and bills") }
            }

            Section("Look") {
                val glassOn by Glass.enabled
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Glass look (preview)", fontWeight = FontWeight.Medium)
                        Text(
                            "Frosted-glass bars over a soft colour background on the home and chat screens. " +
                                "Messages, OTPs and scam warnings stay on solid backgrounds so they're easy to read. " +
                                "Uses a little more battery.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = glassOn, onCheckedChange = { Glass.set(it) })
                }
            }

            Section("Privacy") {
                val canLock = remember {
                    BiometricManager.from(context).canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
                    ) == BiometricManager.BIOMETRIC_SUCCESS
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("App lock", fontWeight = FontWeight.Medium)
                        Text(
                            if (canLock) "Ask for fingerprint or screen lock when opening the app"
                            else "Set up a screen lock on the phone first",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = appLock, enabled = canLock, onCheckedChange = { appLock = it; Graph.prefs.appLock = it; ScreenGuard.apply(context) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Hide from screen sharing", fontWeight = FontWeight.Medium)
                        Text(
                            "Shows this app as a black screen to screen-sharing apps (like AnyDesk or TeamViewer), " +
                                "screen recordings and screenshots, so nobody watching your screen can see your OTPs. " +
                                "You also can't take screenshots of the app while this is on.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = screenProtect, onCheckedChange = {
                        screenProtect = it; Graph.prefs.screenProtect = it; ScreenGuard.apply(context)
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Archive old OTPs", fontWeight = FontWeight.Medium)
                        Text(
                            if (otpDays > 0) "OTP messages older than ${daysLabel(otpDays)} move to Archived OTPs. Nothing is deleted."
                            else "Move old OTP messages out of your inbox. Nothing is deleted.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = otpDays > 0, onCheckedChange = { on ->
                        if (on) pendingOtpDays = 7 else { otpDays = 0; Graph.prefs.otpArchiveDays = 0 }
                    })
                }
                if (otpDays > 0) {
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 3, 7, 30).forEach { d ->
                            FilterChip(
                                selected = otpDays == d,
                                onClick = { if (d != otpDays) pendingOtpDays = d },
                                label = { Text(daysLabel(d)) },
                            )
                        }
                    }
                }
                if (otpDays > 0 || archivedCount > 0) {
                    OutlinedButton(onClick = { nav.push(Screen.ArchivedOtps) }) { Text("Archived OTPs ($archivedCount)") }
                }
                Text(
                    "This app has no internet permission, so Android won't let it send your messages anywhere. " +
                        "Android's settings screens don't list that permission, but anyone can confirm it in the " +
                        "app's public source code, where every build is checked for it.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            Section("Organize") {
                OutlinedButton(onClick = { nav.push(Screen.Blocked) }) { Text("Blocked senders") }
                OutlinedButton(enabled = op?.running != true, onClick = { confirmRecategorize = true }) { Text("Re-sort all messages into categories") }
            }

            Section("About") {
                // A small surprise: 7 taps on the version, like Android's own.
                var taps by remember { mutableStateOf(0) }
                Text(
                    "Offline SMS Organizer ${BuildConfig.VERSION_NAME}" + if (taps in 4..6) " · ${7 - taps} more…" else "",
                    Modifier.clickable(interactionSource = null, indication = null) {
                        taps++
                        if (taps >= 7) { taps = 0; nav.push(Screen.YearInSms) }
                    },
                )
                Text(
                    "Messages stay on this phone. Picture and group messages (MMS) can be received; sending them isn't supported yet.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }

    pendingOtpDays?.let { d ->
        val n by produceState<Int?>(null, d) {
            value = withContext(Dispatchers.IO) { Graph.store.countArchivableOtps(System.currentTimeMillis() - d * 86_400_000L) }
        }
        AlertDialog(
            onDismissRequest = { pendingOtpDays = null },
            title = { Text("Archive OTPs older than ${daysLabel(d)}?") },
            text = {
                Text(
                    (n?.let { "$it OTP message${if (it == 1) "" else "s"} will be archived now" } ?: "Counting…") +
                        ", and newer ones as they get older.\n\nNothing is deleted. They stay in your phone's SMS storage " +
                        "and in backups, and you can restore them any time from Archived OTPs."
                )
            },
            confirmButton = {
                TextButton(enabled = n != null, onClick = {
                    pendingOtpDays = null
                    otpDays = d
                    Graph.prefs.otpArchiveDays = d
                    scope.launch(Dispatchers.IO) { Graph.archiveOldOtps() }
                }) { Text("Archive") }
            },
            dismissButton = { TextButton(onClick = { pendingOtpDays = null }) { Text("Cancel") } },
        )
    }

    passwordDialog?.let { changing ->
        SetBackupPasswordDialog(changing = changing, onDismiss = { passwordDialog = null }) { pw ->
            passwordDialog = null
            Ops.run(if (changing) "Changing backup password" else "Protecting backups") { _ ->
                withContext(Dispatchers.IO) { try { Graph.backupKey.setPassword(pw) } finally { pw.fill(' ') } }
                protectedBackups = true
                if (changing) "Password changed. New backups use the new password; older ones keep the old one."
                else "Backups are now password-protected. Keep the password somewhere safe."
            }
        }
    }
    if (confirmUnprotect) {
        AlertDialog(
            onDismissRequest = { confirmUnprotect = false },
            title = { Text("Stop protecting backups?") },
            text = {
                Text(
                    "New backups will be plain XML files that anyone with the file can read. " +
                        "Backups you already made stay protected and still need the password to open."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnprotect = false
                    Graph.backupKey.clear()
                    protectedBackups = false
                }) { Text("Turn off") }
            },
            dismissButton = { TextButton(onClick = { confirmUnprotect = false }) { Text("Keep protection") } },
        )
    }
    passwordFor?.let { uri ->
        EnterBackupPasswordDialog(onDismiss = { passwordFor = null }) { pw ->
            passwordFor = null
            Ops.run("Importing backup file") { p ->
                try { Backup.importFrom(context, uri, pw, p).describe() } finally { pw.fill(' ') }
            }
        }
    }
    if (confirmRecategorize) {
        AlertDialog(
            onDismissRequest = { confirmRecategorize = false },
            title = { Text("Re-sort all messages?") },
            text = { Text("Categories are worked out again for every message. Senders you moved or blocked keep your choice.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRecategorize = false
                    Ops.run("Re-sorting messages") { p ->
                        val n = withContext(Dispatchers.IO) { Graph.store.reclassifyAll(p) }
                        Graph.store.notifyChanged()
                        "$n messages changed category."
                    }
                }) { Text("Re-sort") }
            },
            dismissButton = { TextButton(onClick = { confirmRecategorize = false }) { Text("Cancel") } },
        )
    }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            content()
        }
    }
}

@Composable
fun OpCard(op: OpState, showDismiss: Boolean = true) {
    Section(op.title) {
        if (op.running) {
            if (op.total > 0) {
                LinearProgressIndicator(progress = { op.done.toFloat() / op.total }, modifier = Modifier.fillMaxWidth())
                Text("${op.done} of ${op.total}")
            } else {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                if (op.done > 0) Text("${op.done} done")
            }
        } else {
            Text(op.result ?: "Done", color = if (op.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            if (showDismiss) TextButton(onClick = { Ops.dismiss() }, modifier = Modifier.align(Alignment.End)) { Text("OK") }
        }
    }
}

@Composable
fun RestrictedSettingsHelp() {
    val context = LocalContext.current
    Text(
        "If Android won't let you allow SMS access (\"Restricted setting\"): open App info, tap ⋮ (top right) › " +
            "Allow restricted settings, then come back and allow again.",
        style = MaterialTheme.typography.bodySmall,
    )
    OutlinedButton(onClick = {
        context.tryStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
    }) { Text("Open App info") }
}

private const val NO_FILES_APP = "This phone has no Files app to choose a place with"

val OnboardingPermissions = arrayOf(
    Manifest.permission.READ_SMS,
    Manifest.permission.RECEIVE_SMS,
    Manifest.permission.SEND_SMS,
    Manifest.permission.READ_CONTACTS,
    Manifest.permission.READ_PHONE_STATE,
    Manifest.permission.POST_NOTIFICATIONS,
)

fun daysLabel(d: Int) = if (d == 1) "1 day" else "$d days"
