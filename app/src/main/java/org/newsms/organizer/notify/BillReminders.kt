package org.newsms.organizer.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import org.newsms.organizer.Graph
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Daily check, around 9 am, for bills due within 3 days. */
object BillReminders {
    private const val WORK = "bill_reminders"

    fun schedule(context: Context) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(9, 0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val req = PeriodicWorkRequestBuilder<BillReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(WORK)

    /**
     * Reminds once when a bill is 3 days or less away, and once more on the due day.
     * Bills marked paid, or confirmed paid by the biller, are skipped.
     */
    fun check(context: Context) {
        if (!Graph.prefs.billReminders || !Graph.prefs.onboardingDone) return
        val money = Graph.money
        money.indexNew()
        val today = LocalDate.now().toEpochDay()
        for (bill in money.openBills(today)) {
            val days = bill.dueEpochDay - today
            val stage = when {
                days < 0 -> 0
                days == 0L -> 2
                days <= 3 -> 1
                else -> 0
            }
            if (stage > 0 && money.reminded(bill.messageId) < stage) {
                Notifier.showBillReminder(context, bill, today)
                money.setReminded(bill.messageId, stage)
            }
        }
    }
}

class BillReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { BillReminders.check(applicationContext) }
        return Result.success()
    }
}
