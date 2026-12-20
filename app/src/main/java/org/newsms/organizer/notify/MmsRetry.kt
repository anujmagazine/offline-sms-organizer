package org.newsms.organizer.notify

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.newsms.organizer.sms.MmsDownloader
import java.util.concurrent.TimeUnit

/** Tries failed picture-message downloads again a little later. */
class MmsRetry(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        MmsDownloader.retryAll(applicationContext)
        return Result.success()
    }

    companion object {
        fun schedule(context: Context, delayMinutes: Long = 5) {
            val req = OneTimeWorkRequestBuilder<MmsRetry>().setInitialDelay(delayMinutes, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniqueWork("mms_retry", ExistingWorkPolicy.REPLACE, req)
        }
    }
}
