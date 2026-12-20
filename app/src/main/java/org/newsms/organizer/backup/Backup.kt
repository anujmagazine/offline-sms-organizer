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
import java.io.BufferedWriter
import java.io.InputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object Backup {

    fun suggestedFileName(): String =
        "sms-backup-" + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".xml"

    /** Writes every message in the app to [uri]. Returns the number written. */
    suspend fun exportTo(context: Context, uri: Uri, progress: (Int, Int) -> Unit = { _, _ -> }): Int =
        withContext(Dispatchers.IO) {
            val store = Graph.store
            val total = store.smsCount()
            var n = 0
            val stream = context.contentResolver.openOutputStream(uri, "wt")
                ?: error("Could not open the file for writing")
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
            Graph.prefs.lastBackupInfo = "$n messages"
            n
        }

    /** Imports an XML backup file into the app (duplicates are skipped). Does not touch the phone's SMS database. */
    suspend fun importFrom(context: Context, uri: Uri, progress: (Int, Int) -> Unit = { _, _ -> }): ImportSummary =
        withContext(Dispatchers.IO) {
            val input = context.contentResolver.openInputStream(uri) ?: error("Could not open the file")
            input.use { importStream(Graph.store, it, progress) }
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
        val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(7, TimeUnit.DAYS).build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun cancelWeekly(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    /** Creates a new backup file inside the folder the user picked. */
    suspend fun backupToFolder(context: Context, treeUri: Uri): Int {
        val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        val file = DocumentsContract.createDocument(context.contentResolver, parent, "text/xml", suggestedFileName())
            ?: error("Could not create a file in the backup folder")
        return exportTo(context, file)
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
            Result.retry()
        }
    }
}
