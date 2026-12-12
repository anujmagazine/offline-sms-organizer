package org.newsms.organizer.core

enum class Category(val label: String) {
    PERSONAL("Personal"),
    TRANSACTIONS("Transactions"),
    OTP("OTP"),
    PROMOTIONS("Promotions"),
    SPAM("Spam");

    companion object {
        fun fromName(name: String?): Category? = entries.firstOrNull { it.name == name }
    }
}

/** The user's choice for one sender (conversation). */
data class SenderRule(
    val threadKey: String,
    val category: Category?,
    val blocked: Boolean,
)
