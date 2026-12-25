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
        /** 5 minutes, then 20 minutes, 1 hour 20 and 5 hours 20: mobile data may be off for a while. */
        fun delayMinutes(attempts: Int): Long = 5L shl (2 * (attempts - 1).coerceIn(0, 3))

        fun schedule(context: Context, attempts: Int) {
            val req = OneTimeWorkRequestBuilder<MmsRetry>().setInitialDelay(delayMinutes(attempts), TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniqueWork("mms_retry", ExistingWorkPolicy.REPLACE, req)
        }
    }
}
