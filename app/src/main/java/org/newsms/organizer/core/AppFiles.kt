package org.newsms.organizer.core

import java.io.File
import java.util.zip.ZipFile

/** Recognises Android app installers sent as attachments. Fraudsters use them to take over phones and read OTPs. */
object AppFiles {
    private const val APK_TYPE = "application/vnd.android.package-archive"
    private val endings = listOf(".apk", ".apks", ".apkm", ".xapk")

    /** By what the sender calls it. */
    fun looksLikeApp(contentType: String, name: String?): Boolean =
        contentType.lowercase().substringBefore(';').trim() == APK_TYPE ||
            name?.lowercase()?.trim()?.let { n -> endings.any { n.endsWith(it) } } == true

    /** By what's really inside, because the sender chooses the name and type. */
    fun containsApp(file: File): Boolean = runCatching {
        ZipFile(file).use { zip ->
            zip.entries().asSequence().any { e -> e.name == "AndroidManifest.xml" || endings.any { e.name.lowercase().endsWith(it) } }
        }
    }.getOrDefault(false)

    /** The type to open an attachment with. A vague type such as "application/…" would also offer the app installer. */
    fun safeType(contentType: String): String {
        val t = contentType.lowercase().substringBefore(';').trim()
        return if (Regex("[a-z0-9.+-]+/[a-z0-9.+_-]+").matches(t)) t else "application/octet-stream"
    }
}
