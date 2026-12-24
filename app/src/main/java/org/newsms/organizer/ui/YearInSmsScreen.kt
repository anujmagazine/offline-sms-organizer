package org.newsms.organizer.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.newsms.organizer.Graph
import org.newsms.organizer.core.YearInSms
import org.newsms.organizer.core.YearShare
import org.newsms.organizer.sms.ContactNames
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.random.Random

private class YearCard(val emoji: String, val lead: String, val count: Int?, val big: String?, val text: String, val note: String? = null)

private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)
private fun plural(n: Int, one: String, many: String) = if (n == 1) one else many

private val gradients = listOf(
    0xFF4A148C to 0xFF1A237E, 0xFF0D47A1 to 0xFF004D40, 0xFFB23C00 to 0xFF6A1B4D, 0xFF8E1B2E to 0xFF38124A,
    0xFF00574B to 0xFF0B3A66, 0xFF7A1FA2 to 0xFF9C1F55, 0xFF1B5E20 to 0xFF0D3B5E, 0xFF311B92 to 0xFF880E4F,
).map { (a, b) -> Color(a) to Color(b) }

private fun cards(y: YearInSms, advertiser: String?, soFar: Boolean): List<YearCard> = buildList {
    add(YearCard("🎉", "You found it!", null, "Your ${y.year} in SMS", if (soFar) "The year so far, worked out on this phone just now." else "Worked out on this phone just now.", "Nothing was sent anywhere."))
    add(YearCard("📬", "Your phone buzzed for", y.received, null, plural(y.received, "message", "messages"), if (y.sent > 0) "You sent ${YearInSms.number(y.sent)} yourself." else null))
    add(
        if (y.otps > 0) YearCard("🔑", "You were sent", y.otps, null, plural(y.otps, "one-time password", "one-time passwords"), "That's ${YearInSms.number(y.otpDigits)} digits altogether.")
        else YearCard("🔑", "One-time passwords", null, "None", "How do you log in to anything?")
    )
    add(
        if (y.scams > 0) YearCard("🛡️", "Scammers tried their luck", y.scams, null, plural(y.scams, "message looked like a scam", "messages looked like scams"), "Never share an OTP or PIN, whoever asks.")
        else YearCard("🛡️", "Messages that looked like scams", null, "Zero", "Long may it last.", "The app can miss some, so stay careful.")
    )
    y.busiestDay?.let { add(YearCard("🔥", "Your busiest day was", null, dayFormat.format(it), "${YearInSms.number(y.busiestCount)} ${plural(y.busiestCount, "message", "messages")} in one day.")) }
    if (advertiser != null) add(YearCard("📣", "Your most persistent advertiser", null, advertiser, "${YearInSms.number(y.topAdvertCount)} ${plural(y.topAdvertCount, "message", "messages")}. They really like you.", "This name is only shown here. It isn't in the picture you can share."))
    add(YearCard("💬", "And from actual people?", null, "${y.peoplePercent}%", "of your messages were in Personal."))
}

/** Hidden: Settings › About, tap the version 7 times. */
@Composable
fun YearInSmsScreen(nav: NavModel) {
    val context = LocalContext.current
    val today = LocalDate.now()
    // White clock and battery icons over the dark colours, then back to what they were.
    DisposableEffect(Unit) {
        val window = (context as? android.app.Activity)?.window
        val bars = window?.let { androidx.core.view.WindowCompat.getInsetsController(it, it.decorView) }
        val before = bars?.isAppearanceLightStatusBars ?: false
        bars?.isAppearanceLightStatusBars = false
        onDispose { bars?.isAppearanceLightStatusBars = before }
    }
    var year by rememberSaveable { mutableIntStateOf(YearInSms.defaultYear(today)) }
    var data by remember { mutableStateOf<Pair<YearInSms, String?>?>(null) }
    var firstYear by remember { mutableIntStateOf(year) }
    LaunchedEffect(year) {
        data = null
        data = withContext(Dispatchers.IO) {
            firstYear = Graph.store.firstYear() ?: year
            val y = Graph.store.yearInSms(year)
            y to y.topAdvertiser?.let { ContactNames.display(context, it) }
        }
    }
    val loaded = data
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(gradients[0].first, gradients[0].second)))) {
        when {
            loaded == null -> Column(
                Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                CircularProgressIndicator(color = Color.White)
                Text("Counting your $year…", color = Color.White)
            }
            !loaded.first.enough -> Text(
                "Not enough messages from $year to look back on.", Modifier.align(Alignment.Center).padding(32.dp),
                color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            )
            else -> Story(loaded.first, loaded.second, soFar = year == today.year && (today.monthValue < 12 || today.dayOfMonth < 31))
        }
        Row(Modifier.fillMaxWidth().systemBarsPadding().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White, disabledContentColor = Color.White.copy(alpha = 0.3f))
            IconButton(onClick = { nav.pop() }, colors = colors) { Icon(Icons.Default.Close, "Close") }
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (firstYear < today.year) {
                    IconButton(onClick = { year-- }, enabled = year > firstYear, colors = colors) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous year") }
                    Text("$year", color = Color.White, fontWeight = FontWeight.SemiBold)
                    IconButton(onClick = { year++ }, enabled = year < today.year, colors = colors) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next year") }
                }
            }
        }
    }
}

@Composable
private fun Story(y: YearInSms, advertiser: String?, soFar: Boolean) {
    val list = remember(y) { cards(y, advertiser, soFar) }
    val pager = rememberPagerState { list.size + 1 }
    val scope = rememberCoroutineScope()
    val white = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF311B92))
    Box(Modifier.fillMaxSize()) {
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            val g = gradients[page % gradients.size]
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(g.first, g.second)))) {
                val active = pager.currentPage == page
                if (page < list.size) CardPage(list[page], active) else SharePage(y, active)
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (pager.currentPage < list.size) Button(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, colors = white) { Text("Next") }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(list.size + 1) { i -> Box(Modifier.size(7.dp).clip(CircleShape).background(Color.White.copy(alpha = if (i == pager.currentPage) 1f else 0.35f))) }
            }
        }
    }
}

@Composable
private fun CardPage(card: YearCard, active: Boolean) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(active) { if (active) progress.animateTo(1f, tween(1100)) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(start = 32.dp, end = 32.dp, top = 72.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(card.emoji, fontSize = 72.sp)
        Text(card.lead, color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        val big = card.count?.let { YearInSms.number((it * progress.value).toInt()) } ?: card.big.orEmpty()
        val size = when { big.length <= 9 -> 76.sp; big.length <= 14 -> 52.sp; else -> 40.sp }
        Text(big, color = Color.White, fontSize = size, lineHeight = size * 1.1f, fontWeight = FontWeight.Black, textAlign = TextAlign.Center)
        Text(card.text, color = Color.White, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        card.note?.let { Text(it, color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center) }
    }
}

@Composable
private fun SharePage(y: YearInSms, active: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val bitmap = remember(y) { YearPicture.draw(y.forSharing()) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(start = 40.dp, end = 40.dp, top = 64.dp, bottom = 56.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(
            bitmap.asImageBitmap(),
            "Picture to share: ${y.title}. ${y.received} messages, ${y.otps} OTPs, ${y.scams} that looked like scams.",
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)),
        )
        Button(
            onClick = {
                scope.launch {
                    val ok = runCatching { YearPicture.share(context, bitmap, y.year) }.isSuccess
                    if (!ok) context.toast("Couldn't share the picture")
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF311B92)),
        ) {
            Icon(Icons.Default.Share, null, Modifier.padding(end = 8.dp).size(18.dp))
            Text("Share this picture")
        }
        Text(
            "This is exactly what's shared: no names, numbers, amounts or message text.",
            color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
        )
    }
    Confetti(active)
}

@Composable
private fun Confetti(active: Boolean) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(active) { if (active) t.animateTo(1f, tween(3200, easing = LinearEasing)) }
    val bits = remember { List(70) { FloatArray(5) { Random.nextFloat() } } }
    val colors = remember { listOf(0xFFFFD54F, 0xFF4DD0E1, 0xFFFF8A65, 0xFFAED581, 0xFFF48FB1).map { Color(it) } }
    if (t.value <= 0f || t.value >= 1f) return
    Canvas(Modifier.fillMaxSize()) {
        bits.forEachIndexed { i, b ->
            val y = (t.value * (1.1f + b[1]) - b[2] * 0.6f) * size.height
            val x = (b[0] + 0.05f * kotlin.math.sin(t.value * 12f + b[3] * 6f)) * size.width
            rotate(t.value * 720f * (b[4] - 0.5f) + b[3] * 360f, Offset(x, y)) {
                drawRect(colors[i % colors.size], Offset(x, y), Size(9.dp.toPx(), 5.dp.toPx()), alpha = (1f - t.value).coerceIn(0f, 0.3f) / 0.3f)
            }
        }
    }
}

/** Draws the picture to share. It's given a [YearShare], which has no names in it. */
object YearPicture {
    private const val W = 1080
    private const val H = 1350

    fun draw(s: YearShare): Bitmap {
        val bmp = createBitmap(W, H)
        val c = android.graphics.Canvas(bmp)
        c.drawRect(0f, 0f, W.toFloat(), H.toFloat(), Paint().apply {
            shader = LinearGradient(0f, 0f, W.toFloat(), H.toFloat(), intArrayOf(0xFF311B92.toInt(), 0xFF6A1B7A.toInt(), 0xFF9C1F55.toInt()), null, Shader.TileMode.CLAMP)
        })
        fun text(str: String, x: Float, y: Float, size: Float, bold: Boolean = false, alpha: Int = 255, max: Float = W - 140f, center: Boolean = true) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE; this.alpha = alpha; textSize = size
                typeface = if (bold) Typeface.create("sans-serif-black", Typeface.NORMAL) else Typeface.create("sans-serif-medium", Typeface.NORMAL)
                textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
            }
            while (p.measureText(str) > max && p.textSize > 20f) p.textSize -= 2f
            c.drawText(str, x, y, p)
        }
        val mid = W / 2f
        text("My ${s.year} in SMS", mid, 130f, 62f, alpha = 230)
        text(s.emoji, mid, 300f, 140f)
        text(s.title, mid, 420f, 100f, bold = true)

        val tile = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; alpha = 34 }
        val stats = listOf(
            YearInSms.number(s.received) to if (s.received == 1) "message" else "messages",
            YearInSms.number(s.otps) to if (s.otps == 1) "OTP" else "OTPs",
            YearInSms.number(s.scams) to if (s.scams == 1) "looked like a scam" else "looked like scams",
            YearInSms.number(s.topAdvertCount) to "from one advertiser",
        )
        stats.forEachIndexed { i, (big, label) ->
            val x = 70f + (i % 2) * 480f
            val y = 500f + (i / 2) * 260f
            c.drawRoundRect(x, y, x + 460f, y + 240f, 40f, 40f, tile)
            text(big, x + 230f, y + 130f, 96f, bold = true, max = 400f)
            text(label, x + 230f, y + 192f, 40f, alpha = 225, max = 410f)
        }
        s.busiestDay?.let {
            text("Busiest day: ${DateTimeFormatter.ofPattern("d MMMM", Locale.ENGLISH).format(it)}, with ${YearInSms.number(s.busiestCount)} ${if (s.busiestCount == 1) "message" else "messages"}", mid, 1110f, 44f)
        }
        text("Counted on my phone, with no internet access", mid, 1220f, 36f, alpha = 220)
        text("Offline SMS Organizer · free and open source", mid, 1275f, 36f, alpha = 220)
        return bmp
    }

    suspend fun share(context: Context, bitmap: Bitmap, year: Int) {
        val uri = withContext(Dispatchers.IO) {
            val file = File(File(context.cacheDir, "shared").apply { mkdirs() }, "my-$year-in-sms.png")
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            FileProvider.getUriForFile(context, context.packageName + ".files", file)
        }
        val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION).apply { clipData = ClipData.newRawUri(null, uri) }
        context.startActivity(Intent.createChooser(send, null))
    }
}
