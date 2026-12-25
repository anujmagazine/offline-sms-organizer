package org.newsms.organizer.core

/** Extra settings some phone makers need before an app may work in the background. Menu names differ between versions. */
object PhoneTips {
    private fun isOneOf(maker: String, vararg names: String) = names.any { maker.trim().equals(it, ignoreCase = true) }

    /** What else to change so messages and OTPs aren't delayed, or null when the maker needs nothing special. */
    fun background(maker: String): String? = when {
        isOneOf(maker, "samsung") ->
            "On Samsung, also: Settings › Battery › Background usage limits › Never sleeping apps › add Offline SMS Organizer."
        isOneOf(maker, "xiaomi", "redmi", "poco") ->
            "On Xiaomi, Redmi and POCO, also open App info for this app: turn on Autostart, and set Battery saver to No restrictions. " +
                "If bank messages or OTPs are missing, look under Other permissions for notification or service SMS and allow it."
        isOneOf(maker, "oppo", "realme", "oneplus") ->
            "On OPPO, realme and OnePlus, also open App info for this app › Battery usage: allow background activity and auto launch."
        isOneOf(maker, "vivo", "iqoo") ->
            "On vivo and iQOO, also: Settings › Battery › Background power consumption: allow this app, and turn on Autostart for it."
        isOneOf(maker, "huawei", "honor") ->
            "On Huawei and HONOR, also: Settings › Battery › App launch: set this app to Manage manually and allow all three options."
        else -> null
    }

    const val NAMES_VARY = "Menu names can differ a little on your phone."

    fun badge(maker: String): String =
        if (isOneOf(maker, "samsung")) "Unread count on the icon: Settings › Notifications › Advanced settings › App icon badges › Show number."
        else "Unread count on the icon: depends on your home screen app. Many phones show a dot instead of a number."
}
