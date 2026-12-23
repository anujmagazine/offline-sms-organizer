package org.newsms.organizer.ui

import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.graphics.Color
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.newsms.organizer.Graph
import org.newsms.organizer.core.Address
import org.newsms.organizer.core.Category
import org.newsms.organizer.core.SenderRule
import org.newsms.organizer.data.Msg
import org.newsms.organizer.data.SmsType
import org.newsms.organizer.notify.Notifier
import org.newsms.organizer.sms.ContactNames
import org.newsms.organizer.sms.DefaultSms
import org.newsms.organizer.sms.SmsActions
import org.newsms.organizer.sms.Sims

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadScreen(nav: NavModel, threadKey: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tick by Graph.resumeTick.collectAsState()
    val messages by rememberQuery(threadKey, initial = emptyList<Msg>()) { Graph.store.threadMessages(threadKey) }
    val rule by rememberQuery(threadKey, initial = null as SenderRule?) { Graph.store.rule(threadKey) }
    val address = messages.lastOrNull { it.incoming }?.address ?: messages.lastOrNull()?.address ?: threadKey
    val name = remember(address) { ContactNames.display(context, address) }
    val isDefault = remember(tick) { DefaultSms.isDefault(context) }
    val category = messages.lastOrNull { it.category != Category.OTP }?.category ?: messages.lastOrNull()?.category

    var menuOpen by remember { mutableStateOf(false) }
    var confirmDeleteThread by remember { mutableStateOf(false) }
    var chooseCategory by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Msg?>(null) }

    val glass by Glass.enabled
    val hazeState = rememberHazeState()

    LaunchedEffect(threadKey, messages.count { !it.read }) {
        if (messages.any { !it.read && it.incoming }) SmsActions.markThreadRead(context, threadKey)
    }

    Scaffold(
        containerColor = if (glass) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                modifier = if (glass) Modifier.glassBar(hazeState) else Modifier,
                colors = if (glass) glassTopBarColors() else TopAppBarDefaults.topAppBarColors(),
                navigationIcon = {
                    IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                title = {
                    Column {
                        Text(name, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, softWrap = false)
                        val group = org.newsms.organizer.data.Attachments.isGroupAddress(address)
                        val sub = listOfNotNull(
                            if (group) "Group · ${address.split(',').count { it.isNotBlank() } + 1} people"
                            else address.takeIf { it.trim() != name },
                            org.newsms.organizer.core.ScamCheck.senderLabel(address),
                            category?.label,
                            "Blocked".takeIf { rule?.blocked == true },
                        ).joinToString(" · ")
                        if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelMedium)
                    }
                },
                actions = {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Move to category…") }, onClick = { menuOpen = false; chooseCategory = true })
                        DropdownMenuItem(
                            text = { Text(if (rule?.blocked == true) "Unblock sender" else "Block sender") },
                            onClick = {
                                menuOpen = false
                                val block = rule?.blocked != true
                                scope.launch {
                                    SmsActions.setBlocked(threadKey, block)
                                    context.toast(if (block) "Blocked. New messages go to Spam without a notification." else "Unblocked")
                                }
                            },
                        )
                        DropdownMenuItem(text = { Text("Delete conversation") }, onClick = { menuOpen = false; confirmDeleteThread = true })
                    }
                },
            )
        },
        bottomBar = {
            Composer(
                address = address,
                isDefault = isDefault,
                onMakeDefault = { },
                glass = if (glass) hazeState else null,
            )
        },
    ) { padding ->
      // In the glass look the messages scroll under the frosted bars; otherwise they sit between them.
      Box(if (glass) Modifier.fillMaxSize().hazeSource(hazeState) else Modifier.fillMaxSize()) {
        if (glass) GlassBackdrop()
        LazyColumn(
            if (glass) Modifier.fillMaxSize() else Modifier.padding(padding).fillMaxSize(),
            reverseLayout = true,
            contentPadding = if (glass) PaddingValues(
                start = 12.dp, end = 12.dp,
                top = padding.calculateTopPadding() + 8.dp, bottom = padding.calculateBottomPadding() + 8.dp,
            ) else PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        ) {
            val reversed = messages.asReversed()
            items(reversed.size, key = { reversed[it].id }) { i ->
                val m = reversed[i]
                val older = reversed.getOrNull(i + 1)
                Bubble(m, onLongPress = { selected = m })
                if (older == null || dayHeader(older.date) != dayHeader(m.date)) {
                    if (glass) {
                        // A small solid pill, so the date stays readable on the colour background.
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Surface(color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), shape = RoundedCornerShape(50)) {
                                Text(
                                    dayHeader(m.date), Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    } else {
                        Text(
                            dayHeader(m.date), Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
      }
    }

    if (confirmDeleteThread) {
        AlertDialog(
            onDismissRequest = { confirmDeleteThread = false },
            title = { Text("Delete conversation?") },
            text = {
                Text(
                    "${messages.size} messages from $name will be deleted. " +
                        if (isDefault) "They are also removed from the phone's SMS storage. This can't be undone."
                        else "They're removed from this app only; your current SMS app keeps its copy."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteThread = false
                    scope.launch { SmsActions.deleteThread(context, threadKey); nav.pop() }
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteThread = false }) { Text("Cancel") } },
        )
    }

    if (chooseCategory) {
        CategoryDialog(
            current = rule?.category ?: category,
            onDismiss = { chooseCategory = false },
            onChoose = { cat ->
                chooseCategory = false
                scope.launch { SmsActions.setCategory(threadKey, cat); context.toast("Moved to ${cat.label}") }
            },
        )
    }

    selected?.let { m ->
        MessageActionsDialog(
            m, isDefault,
            onDismiss = { selected = null },
            onDelete = { scope.launch { SmsActions.deleteMessages(context, listOf(m.id)) }; selected = null },
            onRetry = { scope.launch { SmsActions.retry(context, m) }; selected = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bubble(m: Msg, onLongPress: () -> Unit) {
    val senderName = if (m.incoming && m.sender != null) {
        val ctx = LocalContext.current
        remember(m.sender) { ContactNames.display(ctx, m.sender) }
    } else null
    val context = LocalContext.current
    val outgoing = !m.incoming
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = if (outgoing) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            color = if (outgoing) colors.primaryContainer else colors.surfaceVariant,
            shape = RoundedCornerShape(
                topStart = 18.dp, topEnd = 18.dp,
                bottomStart = if (outgoing) 18.dp else 4.dp, bottomEnd = if (outgoing) 4.dp else 18.dp,
            ),
            modifier = Modifier.widthIn(max = 310.dp).combinedClickable(onClick = {}, onLongClick = onLongPress),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                if (senderName != null) {
                    Text(senderName, style = MaterialTheme.typography.labelMedium, color = colors.primary,
                        modifier = Modifier.padding(bottom = 2.dp))
                }
                val scam = remember(m.id, m.body) { org.newsms.organizer.core.ScamCheck.check(m.address, m.body, m.incoming) }
                if (scam != null) ScamBanner(scam)
                if (m.mmsId != null) MmsAttachments(m.mmsId)
                if (m.body.isNotEmpty() || m.mmsId == null) MessageText(m.body, flagged = scam != null)
                if (m.otp != null) {
                    FilledTonalButton(
                        onClick = { Notifier.copyOtp(context, m.otp) },
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        modifier = Modifier.padding(top = 6.dp).height(34.dp),
                    ) { Text("Copy OTP ${m.otp}") }
                }
                val status = when (m.type) {
                    SmsType.OUTBOX, SmsType.QUEUED -> " · Sending…"
                    SmsType.FAILED -> " · Not sent — long-press to retry"
                    else -> ""
                }
                val sim = remember(m.subId) { Sims.labelFor(context, m.subId)?.let { " · $it" } ?: "" }
                Text(
                    shortTimeOfDay(m.date) + sim + status,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (m.type == SmsType.FAILED) colors.error else colors.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.End).padding(top = 2.dp),
                )
            }
        }
    }
}

private fun shortTimeOfDay(millis: Long): String =
    java.text.SimpleDateFormat("h:mm a", java.util.Locale.getDefault()).format(java.util.Date(millis))

@Composable
private fun Composer(address: String, isDefault: Boolean, onMakeDefault: () -> Unit, glass: HazeState? = null) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val makeDefault = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        Graph.resumeTick.value++
    }
    Surface(
        tonalElevation = if (glass != null) 0.dp else 3.dp,
        color = if (glass != null) Color.Transparent else MaterialTheme.colorScheme.surface,
        modifier = (if (glass != null) Modifier.glassBar(glass) else Modifier).navigationBarsPadding().imePadding(),
    ) {
        when {
            !Address.canReply(address) -> Text(
                if (org.newsms.organizer.data.Attachments.isGroupAddress(address)) "Replying to group messages isn't supported yet."
                else "This sender doesn't accept replies.",
                Modifier.fillMaxWidth().padding(16.dp), textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            !isDefault -> Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("To reply, make this your default SMS app.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { DefaultSms.requestIntent(context)?.let { makeDefault.launch(it) } }) { Text("Make default") }
            }
            else -> {
                var text by rememberSaveable(address) { mutableStateOf("") }
                val sims = remember { Sims.list(context) }
                var subId by remember { mutableStateOf(Graph.prefs.preferredSubId.takeIf { id -> sims.any { it.subId == id } } ?: sims.firstOrNull()?.subId ?: -1) }
                Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                    if (sims.size > 1) SimPicker(sims, subId) { subId = it; Graph.prefs.preferredSubId = it }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = text, onValueChange = { text = it },
                            placeholder = { Text("Message") },
                            modifier = Modifier.weight(1f), maxLines = 5,
                            colors = if (glass != null) OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
                            ) else OutlinedTextFieldDefaults.colors(),
                        )
                        IconButton(
                            enabled = text.isNotBlank(),
                            onClick = {
                                val body = text
                                text = ""
                                scope.launch {
                                    if (SmsActions.send(context, address, body, subId) < 0) {
                                        if (text.isEmpty()) text = body
                                        context.toast("Couldn't send. Is this still your default SMS app?")
                                    }
                                }
                            },
                        ) { Icon(Icons.AutoMirrored.Filled.Send, "Send") }
                    }
                }
            }
        }
    }
}

@Composable
fun SimPicker(sims: List<org.newsms.organizer.sms.Sim>, subId: Int, onPick: (Int) -> Unit) {
    Row(Modifier.padding(bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sims.forEach { sim ->
            androidx.compose.material3.FilterChip(
                selected = sim.subId == subId,
                onClick = { onPick(sim.subId) },
                label = { Text(sim.label, maxLines = 1) },
            )
        }
    }
}

@Composable
private fun CategoryDialog(current: Category?, onDismiss: () -> Unit, onChoose: (Category) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move sender to") },
        text = {
            Column {
                listOf(Category.PERSONAL, Category.TRANSACTIONS, Category.PROMOTIONS, Category.SPAM).forEach { cat ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = cat == current, onClick = { onChoose(cat) }).padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = cat == current, onClick = { onChoose(cat) })
                        Text(cat.label)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "All messages from this sender, now and in future, go here. OTP codes still appear under OTP.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun MessageActionsDialog(m: Msg, isDefault: Boolean, onDismiss: () -> Unit, onDelete: () -> Unit, onRetry: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Delete message?") },
            text = {
                Text(
                    if (isDefault) "It's also removed from the phone's SMS storage. This can't be undone."
                    else "It's removed from this app only; your current SMS app keeps its copy."
                )
            },
            confirmButton = { TextButton(onClick = onDelete) { Text("Delete") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(fullTime(m.date)) },
        text = {
            Column {
                TextButton(onClick = { clipboard.setText(AnnotatedString(m.body)); context.toast("Copied"); onDismiss() }) { Text("Copy text") }
                if (m.otp != null) TextButton(onClick = { Notifier.copyOtp(context, m.otp); onDismiss() }) { Text("Copy OTP ${m.otp}") }
                if (m.type == SmsType.FAILED && isDefault) TextButton(onClick = onRetry) { Text("Retry sending") }
                TextButton(onClick = { confirmDelete = true }) { Text("Delete…") }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
