package org.newsms.organizer.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TopAppBarDefaults
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.newsms.organizer.Graph
import org.newsms.organizer.core.Category
import org.newsms.organizer.data.Conversation
import org.newsms.organizer.data.SmsType
import org.newsms.organizer.notify.Notifier
import org.newsms.organizer.sms.DefaultSms

private val tabs: List<Category?> =
    listOf(null, Category.PERSONAL, Category.TRANSACTIONS, Category.OTP, Category.PROMOTIONS, Category.SPAM)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(nav: NavModel) {
    val context = LocalContext.current
    val tick by Graph.resumeTick.collectAsState()
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val filter = tabs[tabIndex]
    val conversations by rememberQuery(filter, initial = nav.lists[filter].orEmpty()) {
        Graph.store.conversations(filter).also { nav.lists[filter] = it }
    }
    val unread by rememberQuery(initial = emptyMap<Category?, Int>()) { Graph.store.unreadCounts() }
    val isDefault = remember(tick) { DefaultSms.isDefault(context) }
    val canRead = remember(tick) { Graph.canReadSms() }
    val makeDefault = rememberMakeDefault()

    // At the top of the list, stay there when a new conversation arrives; otherwise it would land out of sight above.
    // Each tab starts at its top.
    val listState = androidx.compose.runtime.key(tabIndex) { androidx.compose.foundation.lazy.rememberLazyListState() }
    val shown = remember { arrayOf(conversations) }
    if (shown[0] !== conversations) {
        shown[0] = conversations
        androidx.compose.runtime.snapshots.Snapshot.withoutReadObservation {
            if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) listState.requestScrollToItem(0)
        }
    }

    val glass by Glass.enabled
    val hazeState = rememberHazeState()

    val notices: @Composable () -> Unit = {
        if (!canRead) {
            InfoCard(
                "SMS permission is off",
                "Allow SMS access in Settings so the app can show your messages.",
                "Open settings"
            ) { nav.push(Screen.Settings) }
        } else if (!isDefault) {
            InfoCard(
                "Preview mode",
                "You're viewing your messages. Your current SMS app still sends and receives. " +
                    "Switch when you're happy with what you see.",
                "Make default"
            ) { makeDefault() }
        }
    }
    val tabRow: @Composable () -> Unit = {
        PrimaryScrollableTabRow(
            selectedTabIndex = tabIndex, edgePadding = 8.dp,
            containerColor = if (glass) Color.Transparent else TabRowDefaults.primaryContainerColor,
            divider = { if (!glass) HorizontalDivider() },
        ) {
            tabs.forEachIndexed { i, cat ->
                val n = unread[cat] ?: 0
                Tab(
                    selected = i == tabIndex,
                    onClick = { tabIndex = i },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(cat?.label ?: "All")
                            if (n > 0 && cat != Category.SPAM) {
                                Spacer(Modifier.width(6.dp))
                                Badge { Text(if (n > 999) "999+" else n.toString()) }
                            }
                        }
                    },
                )
            }
        }
    }
    val emptyText = if (filter == null) "No messages yet. Import them from Settings › Messages on this phone."
        else "Nothing in ${filter.label}."

    Scaffold(
        containerColor = if (glass) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            Column(if (glass) Modifier.glassBar(hazeState) else Modifier) {
                TopAppBar(
                    title = { Text("Messages", maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                    colors = if (glass) glassTopBarColors() else TopAppBarDefaults.topAppBarColors(),
                    actions = {
                        IconButton(onClick = { nav.push(Screen.Upcoming) }) { Icon(Icons.Default.DateRange, "Upcoming") }
                        IconButton(onClick = { nav.push(Screen.Money) }) {
                            Text("₹", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { contentDescription = "Money" })
                        }
                        IconButton(onClick = { nav.push(Screen.Search) }) { Icon(Icons.Default.Search, "Search") }
                        IconButton(onClick = { nav.push(Screen.Settings) }) { Icon(Icons.Default.Settings, "Settings") }
                    },
                )
                if (glass) tabRow()
            }
        },
        floatingActionButton = {
            if (isDefault) {
                ExtendedFloatingActionButton(
                    onClick = { nav.push(Screen.NewMessage()) },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text("New") },
                )
            }
        },
    ) { padding ->
        if (glass) {
            // Content runs under the glass header; the header blurs it.
            Box(Modifier.fillMaxSize().hazeSource(hazeState)) {
                GlassBackdrop()
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = padding.calculateTopPadding() + 6.dp, bottom = 96.dp),
                ) {
                    item { notices() }
                    if (canRead && (filter == null || filter == Category.TRANSACTIONS)) item { UpcomingCard { nav.push(Screen.Upcoming) } }
                    if (conversations.isEmpty()) item {
                        Text(
                            emptyText, Modifier.fillMaxWidth().padding(32.dp),
                            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(conversations, key = { it.threadKey }) { conv ->
                        // Solid card: the conversation text never sits on glass.
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(20.dp),
                            border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            ConversationRow(conv, showOtpButton = conv.otp != null) { nav.push(Screen.Thread(conv.threadKey)) }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.padding(padding).fillMaxSize()) {
                tabRow()
                // Everything else scrolls: with large text or a small screen the cards could otherwise fill it.
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 88.dp)) {
                    item { notices() }
                    if (canRead && (filter == null || filter == Category.TRANSACTIONS)) item { UpcomingCard { nav.push(Screen.Upcoming) } }
                    if (conversations.isEmpty()) item {
                        Text(
                            emptyText, Modifier.fillMaxWidth().padding(32.dp),
                            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(conversations, key = { it.threadKey }) { conv ->
                        ConversationRow(conv, showOtpButton = conv.otp != null) {
                            nav.push(Screen.Thread(conv.threadKey))
                        }
                        HorizontalDivider(Modifier.padding(start = 72.dp), thickness = 0.5.dp)
                    }
                }
            }
        }
    }
}

@Composable
fun ConversationRow(conv: Conversation, showOtpButton: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val name = contactName(conv.address)
    val bold = conv.unread > 0
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(name, conv.category)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                (if (conv.type != SmsType.INBOX) "You: " else "") +
                    org.newsms.organizer.data.Attachments.displayText(conv.snippet, conv.attachments).replace('\n', ' '),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium,
                color = if (bold) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
            )
            val scam = remember(conv.address, conv.snippet, conv.type) {
                org.newsms.organizer.core.ScamCheck.check(conv.address, conv.snippet, conv.type == SmsType.INBOX)
            }
            if (scam != null) {
                Text(
                    if (scam.level == org.newsms.organizer.core.ScamCheck.Level.DANGER) "⚠ Looks like a scam" else "⚠ Be careful",
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    color = if (scam.level == org.newsms.organizer.core.ScamCheck.Level.DANGER) MaterialTheme.colorScheme.error else cautionColor(),
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (showOtpButton && conv.otp != null) {
                FilledTonalButton(
                    onClick = { Notifier.copyOtp(context, conv.otp) },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.padding(top = 4.dp).heightIn(min = 32.dp),
                ) { Text("Copy OTP ${conv.otp}") }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                shortTime(conv.date), style = MaterialTheme.typography.labelMedium,
                color = if (bold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (conv.unread > 0) Badge { Text(conv.unread.toString()) }
        }
    }
}

@Composable
fun InfoCard(title: String, text: String, action: String?, onAction: () -> Unit = {}) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(text, style = MaterialTheme.typography.bodySmall)
            if (action != null) {
                TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End)) { Text(action) }
            } else {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
