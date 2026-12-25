package org.newsms.organizer.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import org.newsms.organizer.core.ScamCheck

private val CautionContainer = Color(0xFFFFF3CD)
private val OnCaution = Color(0xFF5C4300)

/** Warning shown above a message that looks like a scam, with the reasons in plain words. */
@Composable
fun ScamBanner(result: ScamCheck.Result) {
    val danger = result.level == ScamCheck.Level.DANGER
    val container = if (danger) MaterialTheme.colorScheme.errorContainer else CautionContainer
    val onContainer = if (danger) MaterialTheme.colorScheme.onErrorContainer else OnCaution
    Surface(color = container, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = onContainer)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (danger) "Looks like a scam" else "Be careful with this message",
                    color = onContainer, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall,
                )
            }
            result.reasons.forEach {
                Text("• $it", color = onContainer, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
            }
            Text(
                "Never share an OTP, PIN, CVV or password. If you've lost money, call 1930 (cyber-crime helpline).",
                color = onContainer, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/**
 * Message text with its links highlighted. Tapping a link never opens it straight away:
 * it first shows the real website and anything risky about it.
 */
@Composable
fun MessageText(body: String, flagged: Boolean, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge) {
    val links = remember(body) { ScamCheck.links(body) }
    var asking by remember { mutableStateOf<ScamCheck.Link?>(null) }
    if (links.isEmpty()) {
        Text(body, style = style)
    } else {
        val linkColor = MaterialTheme.colorScheme.primary
        val riskyColor = riskColor()
        val text = remember(body, links, linkColor, riskyColor) {
            buildAnnotatedString {
                var at = 0
                for (l in links) {
                    append(body.substring(at, l.start))
                    val spanStyle = SpanStyle(color = if (l.risky) riskyColor else linkColor, textDecoration = TextDecoration.Underline)
                    withLink(LinkAnnotation.Clickable(l.text, TextLinkStyles(spanStyle)) { asking = l }) { append(l.text) }
                    at = l.end
                }
                append(body.substring(at))
            }
        }
        Text(text, style = style)
    }
    asking?.let { link -> LinkCheckDialog(link, flagged) { asking = null } }
}

@Composable
private fun LinkCheckDialog(link: ScamCheck.Link, messageFlagged: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val risky = link.risky || messageFlagged
    fun open() {
        onDismiss()
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link.url)).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (e: ActivityNotFoundException) {
            context.toast("No app can open this link")
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = if (risky) ({ Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) }) else null,
        title = { Text(if (risky) "This link may be unsafe" else "Open this link?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Website", style = MaterialTheme.typography.labelMedium)
                Text(link.host, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                link.risks.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp)) }
                if (messageFlagged && !link.risky) {
                    Text("• The message itself looks like a scam.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                }
                Text(
                    if (risky) "Don't enter bank details, card numbers, OTPs or passwords on a site you reached from an SMS. " +
                        "If unsure, open your bank's own app instead."
                    else "It opens in your browser. Check the website name before entering anything.",
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp),
                )
            }
        },
        confirmButton = {
            if (risky) Button(onClick = onDismiss) { Text("Don't open") }
            else Button(onClick = { open() }) { Text("Open") }
        },
        dismissButton = {
            if (risky) TextButton(onClick = { open() }) { Text("Open anyway") }
            else TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
