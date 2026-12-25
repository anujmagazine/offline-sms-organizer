package org.newsms.organizer.ui

import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.newsms.organizer.Graph
import org.newsms.organizer.core.Address
import org.newsms.organizer.data.Msg
import org.newsms.organizer.sms.DefaultSms
import org.newsms.organizer.sms.Sims
import org.newsms.organizer.sms.SmsActions

// ---------------- Search ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(nav: NavModel) {
    val context = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Msg>>(emptyList()) }
    val changes by Graph.store.changes.collectAsState()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(query, changes) {
        delay(250)
        results = withContext(Dispatchers.IO) { Graph.store.search(query) }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = {
                    TextField(
                        value = query, onValueChange = { query = it },
                        placeholder = { Text("Search messages") },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        ),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize().imePadding()) {
            if (query.isNotBlank() && results.isEmpty()) {
                item { Text("No matches", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(results, key = { it.id }) { m ->
                val name = contactName(m.address)
                Row(
                    Modifier.fillMaxWidth().clickable { nav.push(Screen.Thread(m.threadKey)) }.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(name, m.category)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row {
                            Text(name, Modifier.weight(1f), maxLines = 1, fontWeight = FontWeight.Medium)
                            Text(shortTime(m.date), style = MaterialTheme.typography.labelMedium)
                        }
                        Text(highlight(m.body.replace('\n', ' '), query), maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                HorizontalDivider(Modifier.padding(start = 72.dp), thickness = 0.5.dp)
            }
        }
    }
}

private fun highlight(text: String, query: String): AnnotatedString {
    val words = org.newsms.organizer.data.MessageStore.searchWords(query)
    return buildAnnotatedString {
        append(text)
        // Search in the text itself: lower-casing first can change its length and put the bold in the wrong place.
        for (w in words) {
            var i = text.indexOf(w, ignoreCase = true)
            while (i >= 0) {
                addStyle(SpanStyle(fontWeight = FontWeight.Bold), i, i + w.length)
                i = text.indexOf(w, i + w.length, ignoreCase = true)
            }
        }
    }
}

// ---------------- New message ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewMessageScreen(nav: NavModel, initialAddress: String, initialBody: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tick by Graph.resumeTick.collectAsState()
    val isDefault = remember(tick) { DefaultSms.isDefault(context) }
    var to by rememberSaveable { mutableStateOf(initialAddress) }
    var body by rememberSaveable { mutableStateOf(initialBody) }
    val sims = remember { Sims.list(context) }
    var subId by remember { mutableStateOf(Graph.prefs.preferredSubId.takeIf { id -> sims.any { it.subId == id } } ?: sims.firstOrNull()?.subId ?: -1) }
    val pickContact = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val uri = res.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
                if (c.moveToFirst()) to = Address.tidyInput(c.getString(0) ?: to)
            }
        }.onFailure { context.toast("Couldn't read that contact. Type the number instead.") }
    }
    val makeDefault = rememberMakeDefault()
    val number = Address.tidyInput(to)
    val valid = Address.canReply(number) && body.isNotBlank()
    var sending by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("New message") },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!isDefault) {
                InfoCard("Sending needs default SMS app", "Make Offline SMS Organizer your default SMS app to send messages.", "Make default") {
                    makeDefault()
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = to, onValueChange = { to = it }, label = { Text("To (phone number)") },
                    singleLine = true, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    supportingText = if (number.isEmpty() || Address.canReply(number)) null
                    else ({ Text(if (to.any { it in ",;" }) "One phone number at a time" else "Enter a complete phone number") }),
                )
                IconButton(onClick = {
                    pickContact.tryLaunch(
                        context, android.content.Intent(android.content.Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI),
                        "No contacts app found. Type the number instead.",
                    )
                }) { Icon(Icons.Default.Person, "Pick contact") }
            }
            if (sims.size > 1) SimPicker(sims, subId) { subId = it; Graph.prefs.preferredSubId = it }
            OutlinedTextField(
                value = body, onValueChange = { body = it }, label = { Text("Message") },
                modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 10,
            )
            Button(
                enabled = isDefault && valid && !sending,
                onClick = {
                    sending = true // a second tap must not send (and charge for) it twice
                    val address = number
                    val text = body
                    scope.launch {
                        val id = SmsActions.send(context, address, text, subId)
                        if (id >= 0) nav.replace(Screen.Thread(Address.threadKey(address)))
                        else { sending = false; context.toast("Couldn't send. Check the number.") }
                    }
                },
                modifier = Modifier.align(Alignment.End),
            ) { Text("Send") }
        }
    }
}

// ---------------- Blocked senders ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedScreen(nav: NavModel) {
    val scope = rememberCoroutineScope()
    val blocked by rememberQuery(initial = emptyList<String>()) { Graph.store.blockedSenders() }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Blocked senders") },
            )
        },
    ) { padding ->
        if (blocked.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    "No blocked senders. To block one, open its conversation › ⋮ › Block sender.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(Modifier.padding(padding)) {
                items(blocked, key = { it }) { key ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(key, Modifier.weight(1f).clickable { nav.push(Screen.Thread(key)) })
                        TextButton(onClick = { scope.launch { SmsActions.setBlocked(key, false) } }) { Text("Unblock") }
                    }
                    HorizontalDivider(thickness = 0.5.dp)
                }
            }
        }
    }
}
