package org.newsms.organizer.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.newsms.organizer.Graph
import org.newsms.organizer.core.EventMath
import org.newsms.organizer.core.MoneyBill
import org.newsms.organizer.core.MoneyMath
import org.newsms.organizer.core.UpcomingEvent
import org.newsms.organizer.notify.EventReminders
import org.newsms.organizer.notify.Notifier
import org.newsms.organizer.sms.ContactNames
import java.time.LocalDate

private sealed class Entry(val key: String, val day: Long, val order: Int) {
    class Trip(val event: UpcomingEvent) : Entry("e" + event.key, event.day, event.minute ?: -1)
    class Bill(val bill: MoneyBill) : Entry("b" + bill.messageId, bill.dueEpochDay, -2)
}

private const val DAY_MS = 86_400_000L

/** Trips, appointments and bills with a date, read from SMS, in one list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpcomingScreen(nav: NavModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val tick by Graph.resumeTick.collectAsState()
    val today = LocalDate.now().toEpochDay()
    val entries by rememberQuery(tick, initial = null as List<Entry>?) {
        Graph.events.indexNew()
        Graph.money.indexNew()
        (Graph.events.upcoming().map { Entry.Trip(it) } + Graph.money.openBills(today).map { Entry.Bill(it) })
            .sortedWith(compareBy({ it.day }, { it.order }))
    }
    var editing by remember { mutableStateOf<UpcomingEvent?>(null) }

    fun change(block: () -> Unit) = scope.launch {
        withContext(Dispatchers.IO) { block(); EventReminders.update(context.applicationContext) }
        Graph.store.notifyChanged()
    }

    fun remove(e: UpcomingEvent) {
        change { Graph.events.setHidden(e.key, true) }
        Notifier.cancelEvent(context, e.key)
        scope.launch {
            if (snackbar.showSnackbar("Removed. The message is still there.", "Undo", withDismissAction = true) == SnackbarResult.ActionPerformed)
                change { Graph.events.setHidden(e.key, false) }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Upcoming") },
                navigationIcon = { IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val list = entries
        if (list == null) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            if (list.isEmpty()) item {
                Text(
                    "Nothing coming up. When a train, flight, bus, appointment or bill SMS arrives, it shows here.",
                    Modifier.padding(24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            list.groupBy { if (it.day < today) "Overdue" else EventMath.dayText(it.day, today) }.forEach { (title, group) ->
                item(key = "h$title") {
                    Text(
                        title, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
                        color = if (title == "Overdue") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }
                items(group, key = { it.key }) { entry ->
                    when (entry) {
                        is Entry.Trip -> TripRow(
                            entry.event, onOpen = { nav.push(Screen.Thread(entry.event.threadKey)) },
                            onEdit = { editing = entry.event }, onRemove = { remove(entry.event) },
                        )
                        is Entry.Bill -> BillRow(
                            entry.bill, today, onOpen = { nav.push(Screen.Thread(entry.bill.threadKey)) },
                            onPaid = {
                                change { Graph.money.markPaid(entry.bill.messageId) }
                                Notifier.cancelBill(context, entry.bill.messageId)
                            },
                        )
                    }
                }
            }
            item {
                Text(
                    "Read on this phone from your SMS, so it can miss things or get them wrong, and it can't know about live delays. " +
                        "Always check your ticket or booking. Messages without a clear date aren't listed.",
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    editing?.let { e ->
        WhenDialog(e, onDismiss = { editing = null }) { day, minute ->
            editing = null
            Notifier.cancelEvent(context, e.key)
            change { Graph.events.setWhen(e.key, day, minute) }
        }
    }
}

@Composable
private fun TripRow(e: UpcomingEvent, onOpen: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit) {
    val context = LocalContext.current
    val from = remember(e.address) { ContactNames.display(context, e.address) }
    var menu by remember { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clickable(onClickLabel = "Open message", onClick = onOpen)) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    e.minute?.let { EventMath.timeText(it) } ?: "Time not in the SMS",
                    style = if (e.minute != null) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                    color = if (e.minute != null && !e.cancelled) MaterialTheme.colorScheme.onSurface else muted,
                    textDecoration = if (e.cancelled) TextDecoration.LineThrough else null,
                )
                Text(e.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(e.seats, e.ref?.let { "PNR/ticket $it" }, from, if (e.edited) "Changed by you" else null).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = muted,
                )
                if (e.cancelled) Text("Cancelled, according to the SMS", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge)
                else if (e.check) Text(
                    "⚠ A later SMS mentions a change. Open the message to check.",
                    color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelLarge,
                )
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                DropdownMenu(menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Open message") }, onClick = { menu = false; onOpen() })
                    if (!e.cancelled) DropdownMenuItem(text = { Text("Change date or time") }, onClick = { menu = false; onEdit() })
                    DropdownMenuItem(text = { Text("Remove from Upcoming") }, onClick = { menu = false; onRemove() })
                }
            }
        }
    }
}

/** Pick the date, then the time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WhenDialog(e: UpcomingEvent, onDismiss: () -> Unit, onSave: (Long, Int?) -> Unit) {
    val dateState = rememberDatePickerState(initialSelectedDateMillis = e.day * DAY_MS)
    val timeState = rememberTimePickerState(initialHour = (e.minute ?: 600) / 60, initialMinute = (e.minute ?: 600) % 60, is24Hour = false)
    var step by remember { mutableStateOf(0) }
    val day = (dateState.selectedDateMillis ?: (e.day * DAY_MS)) / DAY_MS
    if (step == 0) {
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = { TextButton(onClick = { step = 1 }) { Text("Next") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        ) { DatePicker(dateState) }
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("Time") },
            text = { TimePicker(timeState) },
            confirmButton = { TextButton(onClick = { onSave(day, timeState.hour * 60 + timeState.minute) }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { onSave(day, null) }) { Text("No time") } },
        )
    }
}

/**
 * Reminder card on the Home screen: trips and appointments today or tomorrow, and bills due within 3 days.
 * Never shows how much was spent; that lives on the Money screen.
 */
@Composable
fun UpcomingCard(onClick: () -> Unit) {
    val today = LocalDate.now().toEpochDay()
    val tick by Graph.resumeTick.collectAsState()
    val lines by rememberQuery(tick, initial = emptyList<String>()) {
        Graph.events.indexNew()
        Graph.money.indexNew()
        val trips = Graph.events.upcoming().filter { !it.cancelled && it.day - today <= 1 }
            .map { "${EventMath.whenText(it, today)}: ${it.title}" + if (it.check) " (check for changes)" else "" }
        val bills = Graph.money.openBills(today).filter { it.dueEpochDay - today <= 3 }
        trips + when (bills.size) {
            0 -> emptyList()
            1 -> bills[0].let { listOf("${it.billType} bill ${MoneyMath.dueText(it.dueEpochDay, today)}" + (it.amountPaise?.let { a -> " · ${MoneyMath.format(a)}" } ?: "")) }
            else -> listOf("${bills.size} bills due in the next 3 days")
        }
    }
    if (lines.isEmpty()) return
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clickable(onClickLabel = "Open Upcoming", onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            lines.take(3).forEach { Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            if (lines.size > 3) Text("+${lines.size - 3} more", style = MaterialTheme.typography.bodySmall)
        }
    }
}
