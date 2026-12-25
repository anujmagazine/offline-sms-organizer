package org.newsms.organizer.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.MimeTypeMap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.newsms.organizer.core.AppFiles
import org.newsms.organizer.sms.MmsPart
import org.newsms.organizer.sms.PhoneMms
import java.io.File

/** Pictures and other attachments of a picture message, read from the phone's MMS storage. */
@Composable
fun MmsAttachments(mmsId: Long) {
    val context = LocalContext.current
    val parts by produceState(initialValue = emptyList<MmsPart>(), mmsId) {
        value = withContext(Dispatchers.IO) { runCatching { PhoneMms.parts(context, mmsId) }.getOrDefault(emptyList()) }
            .filter { !it.isText && !it.isSmil }
    }
    if (parts.isEmpty()) return
    Column(Modifier.padding(bottom = 6.dp)) {
        parts.forEach { part ->
            if (part.contentType.startsWith("image/", true)) MmsImage(part) else {
                AssistChip(
                    onClick = { openPart(context, part) },
                    label = { Text(attachmentLabel(part)) },
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun MmsImage(part: MmsPart) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(null, part.id) {
        value = withContext(Dispatchers.IO) { loadScaled(context, part, 1080) }
    }
    val b = bitmap
    if (b == null) {
        Text("📷 Photo", Modifier.padding(vertical = 8.dp))
        return
    }
    Image(
        bitmap = b.asImageBitmap(),
        contentDescription = "Photo",
        contentScale = ContentScale.Fit,
        modifier = Modifier.padding(vertical = 2.dp).width(260.dp)
            .aspectRatio((b.width.toFloat() / b.height.coerceAtLeast(1)).coerceIn(0.6f, 2.5f))
            .clip(RoundedCornerShape(12.dp)).clickable { openPart(context, part) },
    )
}

private fun attachmentLabel(part: MmsPart): String {
    val t = part.contentType.lowercase()
    val kind = when {
        t.startsWith("video/") -> "🎥 Video"
        t.startsWith("audio/") -> "🎵 Audio"
        t.contains("vcard") -> "👤 Contact card"
        t.contains("calendar") -> "📅 Event"
        isAppFile(part) -> return "⚠ App file (APK) · blocked for your safety"
        else -> "📎 " + (part.name ?: "File")
    }
    return "$kind · Open"
}

/** Decodes an image part, scaled down so its longest side is at most [maxSide] pixels. */
private fun loadScaled(context: Context, part: MmsPart, maxSide: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(part.uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    context.contentResolver.openInputStream(part.uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}.getOrNull()

private const val APP_FILE_BLOCKED = "For your safety, app files (APK) sent by message can't be opened. Scammers use them to steal OTPs."

/** Opens an attachment in another app, through a private copy shared just for viewing. */
fun openPart(context: Context, part: MmsPart) {
    if (isAppFile(part)) {
        context.toast(APP_FILE_BLOCKED)
        return
    }
    runCatching {
        val type = AppFiles.safeType(part.contentType)
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.delete() }
        val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "bin"
        val file = File(dir, "attachment-${part.id}.$ext")
        if (!file.exists()) {
            val partial = File(dir, file.name + ".tmp") // only a complete copy gets the real name
            context.contentResolver.openInputStream(part.uri)?.use { input -> partial.outputStream().use { input.copyTo(it) } }
            partial.renameTo(file)
        }
        if (AppFiles.containsApp(file)) {
            file.delete()
            context.toast(APP_FILE_BLOCKED)
            return
        }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(view, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure {
        if (it is ActivityNotFoundException) context.toast("No app on this phone can open this") else context.toast("Couldn't open the attachment")
    }
}

/** Android app installers. Fraudsters send these to take over phones and read OTPs. */
internal fun isAppFile(part: MmsPart): Boolean = AppFiles.looksLikeApp(part.contentType, part.name)
