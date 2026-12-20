package org.newsms.organizer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.newsms.organizer.sms.MmsDownloader

/**
 * DEBUG BUILDS ONLY. Hands a carrier "MMS waiting" notice (hex in extra "hex") to the app, as the system's
 * WAP push would. Used on the emulator, whose console can't send raw push messages.
 *   adb shell am broadcast -n org.newsms.organizer.debug/org.newsms.organizer.DebugMmsInject --es hex <hex>
 */
class DebugMmsInject : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val hex = intent.getStringExtra("hex") ?: return
        val bytes = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val push = Intent().putExtra("data", bytes).putExtra("subscription", intent.getIntExtra("sub", -1))
        val pending = goAsync()
        Graph.scope.launch(Dispatchers.IO) {
            try { MmsDownloader.onWapPush(context, push) } finally { pending.finish() }
        }
    }
}
