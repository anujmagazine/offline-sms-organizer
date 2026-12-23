package org.newsms.organizer.core

/**
 * Wording for OTP notifications. Pure Kotlin so it can be unit tested.
 *
 * Many Indian OTP frauds happen while the scammer keeps the victim on a phone or WhatsApp call
 * and asks them to read out the code. When a code arrives during a call we say so loudly.
 */
object OtpGuard {
    const val ALWAYS = "Never share this code with anyone, even someone who says they're from your bank."
    const val ON_CALL =
        "You're on a call right now. If the caller asked for this code, it's a scam: hang up. " +
            "Banks, delivery companies and the police never ask for OTPs."

    /** Notification title. [scamTitle] is the scam-warning title, which wins if present. */
    fun title(otp: String?, name: String, onCall: Boolean, scamTitle: String?): String = when {
        scamTitle != null -> scamTitle
        otp != null && onCall -> "⚠ On a call? Don't share this OTP"
        otp != null -> "OTP $otp · $name"
        else -> name
    }

    /** One-line text shown when the notification is collapsed; null means "show the message". */
    fun collapsedText(otp: String?, onCall: Boolean): String? =
        if (otp != null && onCall) "If the caller asked for this code, hang up. It's a scam." else null

    /** Put before the message text in the expanded notification. */
    fun lead(otp: String?, onCall: Boolean): String = if (otp != null && onCall) "⚠ $ON_CALL\n\n" else ""

    /** Extra lines added under the message text. Empty when the message has no OTP. */
    fun note(otp: String?): String = if (otp == null) "" else "\n\n$ALWAYS"

    /** Short grey line next to the app name. */
    fun subText(otp: String?, onCall: Boolean): String? = when {
        otp == null -> null
        onCall -> null // keep room for the title
        else -> "Never share this code"
    }
}
