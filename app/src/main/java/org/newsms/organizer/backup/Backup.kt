package org.newsms.organizer.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Xml
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.newsms.organizer.Graph
import org.newsms.organizer.data.InsertResult
import org.newsms.organizer.data.Msg
import org.newsms.organizer.data.Source
import org.newsms.organizer.data.MessageStore
import org.newsms.organizer.sms.ContactNames
import org.newsms.organizer.sms.ImportSummary
import org.newsms.organizer.core.BackupCrypto
import org.newsms.organizer.core.BackupPasswordException
import java.io.BufferedInputStream
import java.io.BufferedWriter
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object Backup {

    /** Protected backups are gzipped XML, encrypted with the backup password (see BackupCrypto). */
    const val PROTECTED_EXT = ".osmsbackup"
    const val PROTECTED_MIME = "application/octet-stream"

    /** Names of backup files this app creates. Only these are ever removed by "keep the last N backups". */
    private val ownFileName = Regex("""^sms-backup-\d{4}-\d{2}-\d{2}-\d{4}( \(\d+\))?(\.xml|\.osmsbackup)$""")

    val isProtected: Boolean get() = Graph.backupKey.isSet

    fun suggestedFileName(protected: Boolean = isProtected): String =
        "sms-backup-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + if (protected) PROTECTED_EXT else ".xml"

    /** Writes every message in the app to [uri], password-protected if a backup password is set. Returns the number written. */
    suspend fun exportTo(context: Context, uri: Uri, progress: (Int, Int) -> Unit = { _, _ -> }): Int =
        withContext(Dispatchers.IO) {
            val store = Graph.store
            val total = store.smsCount()
            var n = 0
            // Get the key before opening the file, which empties it.
            val key = if (isProtected) Graph.backupKey.key() ?: error("Backup password is missing; set it again in Settings") else null
            val raw = try {
                openForWriting(context, uri) ?: error("Could not open the file for writing")
            } catch (e: Exception) { key?.fill(0); throw e }
            val stream: OutputStream = if (key != null) {
                try { GZIPOutputStream(BackupCrypto.encrypt(raw, key, Graph.backupKey.params()!!), 64 * 1024) }
                catch (e: Exception) { runCatching { raw.close() }; throw e }
                finally { key.fill(0) }
            } else raw
            BufferedWriter(OutputStreamWriter(stream, Charsets.UTF_8), 64 * 1024).use { out ->
                SmsXml.writeHeader(out, total, System.currentTimeMillis())
                store.forEachMessage { m: Msg ->
                    if (m.mmsId != null) return@forEachMessage // picture messages stay in the phone's MMS storage
                    SmsXml.writeSms(out, m, ContactNames.name(context, m.address))
                    n++
                    if (n % 500 == 0) progress(n, total)
                }
                SmsXml.writeFooter(out)
            }
            progress(n, total)
            Graph.prefs.lastBackupAt = System.currentTimeMillis()
            Graph.prefs.lastBackupInfo = "$n messages" + if (isProtected) ", password-protected" else ""
            n
        }

    /** Some storage apps don't know "wt" (write and empty first). */
    private fun openForWriting(context: Context, uri: Uri): OutputStream? = try {
        context.contentResolver.openOutputStream(uri, "wt")
    } catch (e: Exception) {
        context.contentResolver.openOutputStream(uri, "w")
    }

    /** True if [uri] is a protected backup that this phone's saved key can't open, so the password must be typed. */
    suspend fun needsPassword(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri) ?: error("Could not open the file")
        input.use { s ->
            val start = ByteArray(8)
            val n = readUpTo(s, start)
            if (n < 8 || !BackupCrypto.isProtected(start)) return@withContext false
        }
        val header = context.contentResolver.openInputStream(uri)!!.use { BackupCrypto.readHeader(it) }
        val saved = Graph.backupKey.params()
        val opens = saved != null && saved.salt.contentEquals(header.params.salt) && saved.iterations == header.params.iterations
        !(opens && Graph.backupKey.key()?.also { it.fill(0) } != null)
    }

    /**
     * Imports a backup file (plain XML or password-protected) into the app; duplicates are skipped.
     * Does not touch the phone's SMS database. [password] is needed only when [needsPassword] says so.
     */
    suspend fun importFrom(context: Context, uri: Uri, password: CharArray? = null, progress: (Int, Int) -> Unit = { _, _ -> }): ImportSummary =
        withContext(Dispatchers.IO) {
            val input = BufferedInputStream(context.contentResolver.openInputStream(uri) ?: error("Could not open the file"), 64 * 1024)
            input.use {
                it.mark(16)
                val start = ByteArray(8)
                val n = readUpTo(it, start)
                it.reset()
                if (n < 8 || !BackupCrypto.isProtected(start)) return@withContext importStream(Graph.store, it, progress)
                try {
                    val header = BackupCrypto.readHeader(it)
                    val key = keyFor(header, password) ?: return@withContext ImportSummary(failure = "this backup is password-protected; enter its password")
                    val plain = try { GZIPInputStream(BackupCrypto.decrypt(it, key, header), 64 * 1024) } finally { key.fill(0) }
                    importStream(Graph.store, plain, progress)
                } catch (e: BackupPasswordException) {
                    ImportSummary(failure = "wrong password, or the file is damaged")
                }
            }
        }

    /** Reads until [buf] is full or the stream ends (InputStream.readNBytes needs Android 13). */
    private fun readUpTo(s: InputStream, buf: ByteArray): Int {
        var n = 0
        while (n < buf.size) { val r = s.read(buf, n, buf.size - n); if (r < 0) break; n += r }
        return n
    }

    private fun keyFor(header: BackupCrypto.Header, password: CharArray?): ByteArray? {
        if (password != null) return BackupCrypto.deriveKey(password, header.params)
        val saved = Graph.backupKey.params() ?: return null
        return if (saved.salt.contentEquals(header.params.salt)) Graph.backupKey.key() else null
    }

    fun importStream(store: MessageStore, input: InputStream, progress: (Int, Int) -> Unit = { _, _ -> }): ImportSummary {
        val rules = store.rules()
        val stats = SmsXml.ParseStats()
        val batch = ArrayList<Msg>(500)
        var read = 0
        var result = InsertResult.EMPTY
        var failure: String? = null
        fun flush() {
            if (batch.isEmpty()) return
            result += store.insertAll(batch)
            batch.clear()
            progress(read, stats.declaredCount)
        }
        try {
            SmsXml.parse(input, Xml.newPullParser(), stats) { raw ->
                read++
                batch += store.buildMsg(raw, Source.BACKUP_FILE, rules[org.newsms.organizer.core.Address.threadKey(raw.address)])
                if (batch.size >= 500) flush()
            }
        } catch (e: BackupPasswordException) {
            failure = "the protected backup is damaged or incomplete; messages before the damage were imported"
        } catch (e: Exception) {
            failure = "the file is damaged or not an SMS backup (${e.javaClass.simpleName})"
        }
        flush()
        store.notifyChanged()
        return ImportSummary(
            read = read, result = result, errors = stats.errors,
            skippedMms = stats.mms, skippedOther = stats.skipped, failure = failure,
        )
    }

    // ---------- Automatic weekly backup ----------

    private const val WORK_NAME = "weekly_backup"

    fun scheduleWeekly(context: Context) {
        // First run a week from now: turning the setting on already makes a backup straight away.
        val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(7, TimeUnit.DAYS).setInitialDelay(7, TimeUnit.DAYS)
            .setConstraints(androidx.work.Constraints.Builder().setRequiresBatteryNotLow(true).build()) // waits while the battery is low
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun cancelWeekly(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    /** Creates a new backup file inside the folder the user picked, then removes the oldest beyond the "keep" limit. */
    suspend fun backupToFolder(context: Context, treeUri: Uri): Int {
        // Never write an empty backup (for example on a new phone before restoring): it would
        // count towards "keep the last N" and push a good backup out of the folder.
        if (Graph.store.smsCount() == 0) return 0
        val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        val mime = if (isProtected) PROTECTED_MIME else "text/xml"
        val file = DocumentsContract.createDocument(context.contentResolver, parent, mime, suggestedFileName())
            ?: error("Could not create a file in the backup folder")
        val n = try {
            exportTo(context, file)
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, file) } // don't leave a broken file behind
            throw e
        }
        runCatching { pruneFolder(context, treeUri, Graph.prefs.backupKeep, keepUri = file) }
        return n
    }

    /**
     * Keeps the newest [keep] backup files in the folder and deletes older ones. Only files with
     * this app's own backup names are considered; anything else in the folder is never touched.
     * The newest names sort last because they start with the date. Returns how many were removed.
     */
    fun pruneFolder(context: Context, treeUri: Uri, keep: Int, keepUri: Uri? = null): Int {
        if (keep <= 0) return 0
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        val files = context.contentResolver.query(
            children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null
        )?.use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0) to (c.getString(1) ?: "")) }
        }.orEmpty()
        val old = oldBackupsToRemove(files.map { it.second }, keep)
        var removed = 0
        for ((id, name) in files) {
            if (name !in old) continue
            val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
            if (uri == keepUri) continue
            if (runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false)) removed++
        }
        return removed
    }

    /** Pure rule for [pruneFolder]: which of these file names to remove so only the newest [keep] backups stay. */
    fun oldBackupsToRemove(names: List<String>, keep: Int): Set<String> {
        if (keep <= 0) return emptySet()
        val ours = names.filter { ownFileName.matches(it) }.distinct().sortedByDescending { it.substringBeforeLast('.') }
        return ours.drop(keep).toSet()
    }
}

class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val folder = Graph.prefs.autoBackupFolder ?: return Result.success()
        return try {
            Backup.backupToFolder(applicationContext, Uri.parse(folder))
            Result.success()
        } catch (e: Exception) {
            Graph.prefs.lastBackupInfo = "Automatic backup failed: ${e.javaClass.simpleName}"
            if (runAttemptCount == 2) org.newsms.organizer.notify.Notifier.showBackupFailed(applicationContext)
            Result.retry()
        }
    }
}
