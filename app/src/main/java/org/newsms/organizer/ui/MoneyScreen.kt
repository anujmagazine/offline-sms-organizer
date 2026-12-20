package org.newsms.organizer.ui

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.newsms.organizer.Graph
import org.newsms.organizer.core.MoneyBill
import org.newsms.organizer.core.MoneyKind
import org.newsms.organizer.core.MoneyMath
import org.newsms.organizer.core.MoneySummary
import org.newsms.organizer.core.MoneyTxn
import org.newsms.organizer.notify.Notifier
import org.newsms.organizer.sms.ContactNames
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/** Start and end (exclusive) of a month, in epoch millis. */
fun monthRange(month: YearMonth): Pair<Long, Long> {
    val zone = ZoneId.systemDefault()
    return month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli() to
        month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
}

fun monthName(month: YearMonth): String =
    month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + if (month.year != LocalDate.now().year) " ${month.year}" else ""

private data class MoneyData(val summary: MoneySummary, val bills: List<MoneyBill>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneyScreen(nav: NavModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.now().minusMonths(offset.toLong())
    val today = LocalDate.now().toEpochDay()
    val data by rememberQuery(offset, initial = null as MoneyData?) {
        Graph.money.indexNew()
        val (start, end) = monthRange(month)
        MoneyData(Graph.money.summary(start, end), Graph.money.openBills(today))
    }
    var selected by remember { mutableStateOf<MoneyTxn?>(null) }

    fun change(block: () -> Unit) = scope.launch {
        withContext(Dispatchers.IO) { block() }
        Graph.store.notifyChanged()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Money") },
                navigationIcon = { IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { padding ->
        val d = data
        if (d == null) {
            Column(
                Modifier.padding(padding).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Text("Reading your bank messages…")
            }
            return@Scaffold
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { offset++ }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous month") }
                    Text(monthName(month), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    IconButton(onClick = { offset-- }, enabled = offset > 0) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next month")
                    }
                }
            }
            item { TotalsCard(d.summary) }

            if (offset == 0 && d.bills.isNotEmpty()) {
                item { SectionTitle("Bills to pay") }
                items(d.bills, key = { "bill" + it.messageId }) { bill ->
                    BillRow(bill, today,
                        onOpen = { nav.push(Screen.Thread(bill.threadKey)) },
                        onPaid = {
                            change { Graph.money.markPaid(bill.messageId) }
                            Notifier.cancelBill(context, bill.messageId)
                        })
                }
            }

            if (d.summary.topPlaces.isNotEmpty()) {
                item { SectionTitle("Where it went") }
                items(d.summary.topPlaces, key = { "place" + it.first }) { (name, paise) -> AmountLine(name, paise) }
            }
            if (d.summary.byAccount.size > 1) {
                item { SectionTitle("By account") }
                items(d.summary.byAccount, key = { "acct" + it.first }) { (name, paise) -> AmountLine(name, paise) }
            }

            item { SectionTitle("Transactions") }
            if (d.summary.txns.isEmpty()) {
                item {
                    Text(
                        "No bank transactions found for ${monthName(month)}.",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(d.summary.txns, key = { "txn" + it.messageId }) { txn ->
                TxnRow(txn) { selected = txn }
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp)
            }
            item {
                Text(
                    "Worked out on this phone from SMS in your Transactions tab. It's approximate: some payments " +
                        "don't send an SMS, and a payment that sends two SMS is counted once when they match. " +
                        "Credit card bill payments aren't counted as spending, because the card purchases already are.",
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }

    selected?.let { txn ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(MoneyMath.format(txn.amountPaise)) },
            text = { Text("${txnTitle(txn)}\n${fullTime(txn.date)}") },
            confirmButton = {
                TextButton(onClick = { selected = null; nav.push(Screen.Thread(txn.threadKey)) }) { Text("Open message") }
            },
            dismissButton = {
                TextButton(onClick = { selected = null; change { Graph.money.hide(txn.messageId) } }) { Text("Not a transaction") }
            },
        )
    }
}

@Composable
private fun TotalsCard(s: MoneySummary) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Spent", style = MaterialTheme.typography.labelLarge)
            Text(MoneyMath.format(s.spentPaise), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Received ${MoneyMath.format(s.receivedPaise)}", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text, Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun BillRow(bill: MoneyBill, today: Long, onOpen: () -> Unit, onPaid: () -> Unit) {
    val context = LocalContext.current
    val from = remember(bill.address) { ContactNames.display(context, bill.address) }
    val urgent = bill.dueEpochDay - today <= 1
    Card(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clickable(onClick = onOpen)) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${bill.billType} · $from", fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    MoneyMath.dueText(bill.dueEpochDay, today).replaceFirstChar(Char::uppercase),
                    color = if (urgent) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (urgent) FontWeight.SemiBold else FontWeight.Normal,
                )
                bill.amountPaise?.let { Text(MoneyMath.format(it), style = MaterialTheme.typography.titleMedium) }
            }
            FilledTonalButton(onClick = onPaid) { Text("Mark paid") }
        }
    }
}

@Composable
private fun AmountLine(name: String, paise: Long) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(12.dp))
        Text(MoneyMath.format(paise), fontWeight = FontWeight.Medium)
    }
}

private fun txnTitle(txn: MoneyTxn): String =
    txn.merchant ?: if (txn.kind == MoneyKind.CREDIT) "Money received" else "Payment"

@Composable
private fun TxnRow(txn: MoneyTxn, onClick: () -> Unit) {
    val context = LocalContext.current
    val from = remember(txn.address) { ContactNames.display(context, txn.address) }
    val credit = txn.kind == MoneyKind.CREDIT
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(txnTitle(txn), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(shortTime(txn.date), MoneyMath.accountLabel(txn.channel, txn.account), from).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            (if (credit) "+" else "−") + MoneyMath.format(txn.amountPaise),
            color = if (credit) androidx.compose.ui.graphics.Color(0xFF2E7D32) else MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/** Small card for the Home screen: this month's spending and bills due soon. */
@Composable
fun MoneyHomeCard(onlyWhenBillsDue: Boolean = false, onClick: () -> Unit) {
    val today = LocalDate.now().toEpochDay()
    val month = YearMonth.now()
    val info by rememberQuery(initial = null as Pair<Long, List<MoneyBill>>?) {
        Graph.money.indexNew()
        val (start, end) = monthRange(month)
        Graph.money.summary(start, end).spentPaise to Graph.money.openBills(today)
    }
    val (spent, bills) = info ?: return
    val soon = bills.filter { it.dueEpochDay - today <= 3 }
    if (onlyWhenBillsDue && soon.isEmpty()) return
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Column {
                Text("${monthName(month)}: ${MoneyMath.format(spent)} spent", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    when {
                        soon.size == 1 -> soon[0].let { "${it.billType} bill ${MoneyMath.dueText(it.dueEpochDay, today)}" + (it.amountPaise?.let { a -> " · ${MoneyMath.format(a)}" } ?: "") }
                        soon.size > 1 -> "${soon.size} bills due in the next 3 days"
                        bills.isNotEmpty() -> "${bills.size} upcoming bill${if (bills.size > 1) "s" else ""}"
                        else -> "Tap to see spending and bills"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (soon.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}
