package org.newsms.organizer.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import org.newsms.organizer.data.Msg
import org.newsms.organizer.sms.ContactNames

/** OTP messages moved out of the inbox. Nothing here is deleted; restore brings them back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchivedOtpsScreen(nav: NavModel) {
    val scope = rememberCoroutineScope()
    val messages by rememberQuery(initial = null as List<Msg>?) { Graph.store.archivedMessages() }

    fun restore(block: () -> Unit) = scope.launch {
        withContext(Dispatchers.IO) { block() }
        Graph.store.notifyChanged()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Archived OTPs") },
                navigationIcon = { IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (!messages.isNullOrEmpty()) TextButton(onClick = { restore { Graph.store.restoreAll() } }) { Text("Restore all") }
                },
            )
        },
    ) { padding ->
        val list = messages ?: return@Scaffold
        if (list.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "No archived OTPs.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            return@Scaffold
        }
        LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text(
                    "These are hidden from your tabs and search, but not deleted. They're still in your phone's " +
                        "SMS storage and in backups. Restored messages won't be archived again.",
                    Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(list, key = { it.id }) { m ->
                ArchivedRow(m) { restore { Graph.store.restore(listOf(m.id)) } }
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp)
            }
            if (list.size >= 1000) item {
                Text("Showing the newest 1,000.", Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun ArchivedRow(m: Msg, onRestore: () -> Unit) {
    val context = LocalContext.current
    val name = remember(m.address) { ContactNames.display(context, m.address) }
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row {
                Text(name, Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(shortTime(m.date), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(m.body, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(4.dp))
        TextButton(onClick = onRestore) { Text("Restore") }
    }
}
