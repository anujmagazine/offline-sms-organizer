package org.newsms.organizer.data

import android.content.Context
import androidx.core.content.edit

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var onboardingDone: Boolean
        get() = sp.getBoolean("onboarding_done", false)
        set(v) = sp.edit { putBoolean("onboarding_done", v) }

    /** Highest phone-database id already copied into this app. */
    var lastSyncedSystemId: Long
        get() = sp.getLong("last_synced_system_id", 0L)
        set(v) = sp.edit { putLong("last_synced_system_id", v) }

    /** When the phone's SMS were last copied into this app (epoch millis). */
    var lastSyncAt: Long
        get() = sp.getLong("last_sync_at", 0L)
        set(v) = sp.edit { putLong("last_sync_at", v) }

    /** Highest phone MMS id already copied into this app. */
    var lastSyncedMmsId: Long
        get() = sp.getLong("last_synced_mms_id", 0L)
        set(v) = sp.edit { putLong("last_synced_mms_id", v) }

    var appLock: Boolean
        get() = sp.getBoolean("app_lock", false)
        set(v) = sp.edit { putBoolean("app_lock", v) }

    /** Hide the app's screens from screen sharing, screen recording, screenshots and Recents. */
    var screenProtect: Boolean
        get() = sp.getBoolean("screen_protect", false)
        set(v) = sp.edit { putBoolean("screen_protect", v) }

    /** Optional frosted-glass look for bars and controls. */
    var glass: Boolean
        get() = sp.getBoolean("glass", false)
        set(v) = sp.edit { putBoolean("glass", v) }

    var autoBackupFolder: String?
        get() = sp.getString("auto_backup_folder", null)
        set(v) = sp.edit { putString("auto_backup_folder", v) }

    var lastBackupAt: Long
        get() = sp.getLong("last_backup_at", 0L)
        set(v) = sp.edit { putLong("last_backup_at", v) }

    /** How many automatic backup files to keep in the backup folder (0 = keep all). */
    var backupKeep: Int
        get() = sp.getInt("backup_keep", 4)
        set(v) = sp.edit { putInt("backup_keep", v) }

    var lastBackupInfo: String?
        get() = sp.getString("last_backup_info", null)
        set(v) = sp.edit { putString("last_backup_info", v) }

    /** Show notifications for new messages even while another app is the default SMS app. */
    var notifyWhenNotDefault: Boolean
        get() = sp.getBoolean("notify_when_not_default", true)
        set(v) = sp.edit { putBoolean("notify_when_not_default", v) }

    var billReminders: Boolean
        get() = sp.getBoolean("bill_reminders", true)
        set(v) = sp.edit { putBoolean("bill_reminders", v) }

    /** Reminders for trains, flights, buses and appointments. */
    var eventReminders: Boolean
        get() = sp.getBoolean("event_reminders", true)
        set(v) = sp.edit { putBoolean("event_reminders", v) }

    /** Archive OTP messages older than this many days. 0 = off. */
    var otpArchiveDays: Int
        get() = sp.getInt("otp_archive_days", 0)
        set(v) = sp.edit { putInt("otp_archive_days", v) }

    var preferredSubId: Int
        get() = sp.getInt("preferred_sub_id", -1)
        set(v) = sp.edit { putInt("preferred_sub_id", v) }
}
