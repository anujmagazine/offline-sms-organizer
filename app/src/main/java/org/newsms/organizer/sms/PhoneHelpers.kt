package org.newsms.organizer.sms

import android.Manifest
import android.annotation.SuppressLint
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import org.newsms.organizer.Graph
import org.newsms.organizer.core.Address
import java.util.concurrent.ConcurrentHashMap

object DefaultSms {
    /**
     * True when this app is the default SMS app. Asks the role system first: some phones (seen on a
     * Samsung) give the app the SMS role but leave the older "default SMS package" setting empty.
     */
    fun isDefault(context: Context): Boolean {
        val heldRole = runCatching {
            context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_SMS) == true
        }.getOrDefault(false)
        return heldRole || Telephony.Sms.getDefaultSmsPackage(context) == context.packageName
    }

    /** Android's official "make this the default SMS app" dialog. */
    fun requestIntent(context: Context): Intent? {
        val rm = context.getSystemService(RoleManager::class.java) ?: return null
        return if (rm.isRoleAvailable(RoleManager.ROLE_SMS)) rm.createRequestRoleIntent(RoleManager.ROLE_SMS) else null
    }

    fun defaultAppsSettingsIntent() = Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)
}

data class Sim(val subId: Int, val label: String, val slot: Int)

object Sims {
    @SuppressLint("MissingPermission")
    fun list(context: Context): List<Sim> {
        if (!Graph.hasPermission(Manifest.permission.READ_PHONE_STATE)) return emptyList()
        val sm = context.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
        return runCatching {
            sm.activeSubscriptionInfoList.orEmpty().map {
                Sim(it.subscriptionId, "SIM ${it.simSlotIndex + 1} · ${it.displayName}", it.simSlotIndex)
            }.sortedBy { it.slot }
        }.getOrDefault(emptyList())
    }

    /** SmsManager for a SIM; falls back to the phone's default SMS SIM, then the first active SIM. */
    fun smsManager(context: Context, subId: Int): SmsManager {
        val base = context.getSystemService(SmsManager::class.java)
        // The remembered SIM may have been taken out since; sending on it would always fail.
        val active = list(context)
        var id = if (active.isNotEmpty() && active.none { it.subId == subId }) -1 else subId
        if (id < 0) id = SubscriptionManager.getDefaultSmsSubscriptionId()
        if (id < 0) id = active.firstOrNull()?.subId ?: -1
        return if (id >= 0) base.createForSubscriptionId(id) else base
    }
}

object ContactNames {
    private val cache = ConcurrentHashMap<String, String>()
    @Volatile private var cachedSince = 0L

    /** Contact name for a phone number, or null. */
    fun name(context: Context, address: String): String? {
        if (!Address.isPhoneNumber(address)) return null
        if (!Graph.hasPermission(Manifest.permission.READ_CONTACTS)) return null
        // Look again after a while: a person may have been added to the contacts since.
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - cachedSince > 10 * 60_000L) { cache.clear(); cachedSince = now }
        // The whole number: a foreign number can end in the same 10 digits as a contact, and must not borrow their name.
        val key = address.filter { it.isDigit() || it == '+' }
        cache[key]?.let { return it.ifEmpty { null } }
        val name = runCatching {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(address))
            context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
        cache[key] = name ?: ""
        return name
    }

    fun display(context: Context, address: String): String {
        if (org.newsms.organizer.data.Attachments.isGroupAddress(address)) {
            return address.split(',').map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ") { display(context, it) }
        }
        return name(context, address) ?: if (Address.isPhoneNumber(address)) address.trim() else Address.threadKey(address)
    }

    fun clear() = cache.clear()
}

/**
 * Whether the phone is in a call right now: a normal phone call, or a WhatsApp/other internet
 * call (those use MODE_IN_COMMUNICATION). Reads the audio mode only, so it needs no permission
 * and learns nothing about who is on the call.
 */
object CallState {
    fun onCall(context: Context): Boolean {
        val am = context.getSystemService(android.media.AudioManager::class.java) ?: return false
        return when (am.mode) {
            android.media.AudioManager.MODE_IN_CALL,
            android.media.AudioManager.MODE_IN_COMMUNICATION,
            android.media.AudioManager.MODE_CALL_SCREENING,
            android.media.AudioManager.MODE_CALL_REDIRECT,
            android.media.AudioManager.MODE_COMMUNICATION_REDIRECT -> true
            else -> false
        }
    }
}
