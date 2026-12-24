package org.newsms.organizer.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.newsms.organizer.Graph
import org.newsms.organizer.core.EventMath
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Reminders for trips and appointments. Only the next reminder has an alarm, and it's worked out again after
 * every new message, restart or clock change.
 */
object EventReminders {
    private val lock = Any()

    /** Shows reminders that are due and sets the alarm for the next one. */
    fun update(context: Context) = synchronized(lock) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        fun alarm(id: Int) = PendingIntent.getBroadcast(
            context, id, Intent(context, EventAlarmReceiver::class.java).setAction(ACTION_REMIND),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Two alarms for the same moment: one within 10 minutes, and one that also works while the phone is in
        // deep sleep, which Android may deliver up to an hour late. Whichever comes first shows the reminder.
        val prompt = alarm(0)
        val whileIdle = alarm(1)
        fun cancelAlarms() { alarms.cancel(prompt); alarms.cancel(whileIdle) }
        if (!Graph.prefs.eventReminders || !Graph.prefs.onboardingDone) {
            cancelAlarms()
            return@synchronized
        }
        Graph.events.indexNew()
        val now = LocalDateTime.now()
        val events = Graph.events.upcoming(now)
        for (e in events) {
            val stage = EventMath.dueStage(e, Graph.events.reminded(e), now)
            if (stage > 0) {
                Notifier.showEventReminder(context, e, now.toLocalDate().toEpochDay())
                Graph.events.setReminded(e, stage)
            }
        }
        val next = EventMath.nextReminder(events, now)
        if (next == null) cancelAlarms()
        else {
            val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            alarms.setWindow(AlarmManager.RTC_WAKEUP, at, 10 * 60_000L, prompt)
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, whileIdle)
        }
    }

    const val ACTION_REMIND = "org.newsms.organizer.EVENT_REMINDER"
}

/** The reminder alarm, and the moments when Android forgets alarms or the clock changes. */
class EventAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACTIONS) return
        val pending = goAsync()
        Graph.scope.launch(Dispatchers.IO) {
            try {
                EventReminders.update(context.applicationContext)
                if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
                    if (Graph.prefs.billReminders) BillReminders.schedule(context.applicationContext)
                    if (Graph.prefs.autoBackupFolder != null) org.newsms.organizer.backup.Backup.scheduleWeekly(context.applicationContext)
                }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val ACTIONS = setOf(
            EventReminders.ACTION_REMIND, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED,
        )
    }
}
