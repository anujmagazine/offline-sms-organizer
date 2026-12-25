package org.newsms.organizer.ui

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.newsms.organizer.Graph
import org.newsms.organizer.core.Category
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Runs [query] on a background thread and re-runs it whenever the database changes or [keys] change. */
@Composable
fun <T> rememberQuery(vararg keys: Any?, initial: T, query: () -> T): State<T> {
    val changes by Graph.store.changes.collectAsState()
    return produceState(initial, changes, *keys) {
        value = withContext(Dispatchers.IO) { query() }
    }
}

/** Colours for text on normal backgrounds that stay readable in both light and dark mode. */
@Composable fun cautionColor(): Color = if (isSystemInDarkTheme()) Color(0xFFFFCC66) else Color(0xFF8A6100)
@Composable fun riskColor(): Color = if (isSystemInDarkTheme()) Color(0xFFFF8A80) else Color(0xFFC62828)
@Composable fun creditColor(): Color = if (isSystemInDarkTheme()) Color(0xFF81C784) else Color(0xFF2E7D32)

fun categoryColor(category: Category): Color = when (category) {
    Category.PERSONAL -> Color(0xFF1E88E5)
    Category.TRANSACTIONS -> Color(0xFF2E7D32)
    Category.OTP -> Color(0xFFEF6C00)
    Category.PROMOTIONS -> Color(0xFF8E24AA)
    Category.SPAM -> Color(0xFFC62828)
}

@Composable
fun Avatar(name: String, category: Category, modifier: Modifier = Modifier) {
    val letter = name.firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "#"
    Box(
        modifier = modifier.size(44.dp).clip(CircleShape).background(categoryColor(category)),
        contentAlignment = Alignment.Center,
    ) {
        Text(letter, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
    }
}

fun shortTime(millis: Long): String {
    if (millis <= 0) return ""
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    return when {
        DateUtils.isToday(millis) -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(millis))
        now.get(Calendar.YEAR) == then.get(Calendar.YEAR) -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(millis))
        else -> SimpleDateFormat("d MMM yy", Locale.getDefault()).format(Date(millis))
    }
}

fun fullTime(millis: Long): String =
    SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault()).format(Date(millis))

fun dayHeader(millis: Long): String = when {
    DateUtils.isToday(millis) -> "Today"
    DateUtils.isToday(millis + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
    else -> SimpleDateFormat("EEE, d MMM yyyy", Locale.getDefault()).format(Date(millis))
}

fun Context.toast(text: String) = android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
