package org.newsms.organizer.core

import java.security.MessageDigest

/** Helpers for SMS sender addresses: phone numbers, short codes and Indian DLT headers like "VM-HDFCBK-S". */
object Address {
    // Indian DLT headers: two-letter operator/circle prefix, the brand header, optional type suffix.
    // Suffix: P = promotional, S = service, T = transactional, G = government.
    private val dltRegex = Regex("^[A-Z]{2}-([A-Z0-9]{2,})(?:-([PSTG]))?$")
    private val whitespace = Regex("\\s+")

    fun isPhoneNumber(raw: String): Boolean {
        val t = raw.trim()
        if (t.isEmpty()) return false
        if (!t.all { it.isDigit() || it in "+-() ." }) return false
        return t.count { it.isDigit() } >= 7
    }

    /**
     * Tidies a typed, pasted or picked number: numbers copied from chats and contacts often carry invisible
     * marks, special spaces or long dashes, which would make a good number look invalid.
     */
    fun tidyInput(raw: String): String = buildString {
        for (c in raw) when {
            c.category == CharCategory.FORMAT || c.category == CharCategory.CONTROL -> Unit
            c.category == CharCategory.DASH_PUNCTUATION -> append('-')
            c.isWhitespace() -> append(' ')
            c.isDigit() -> append(Character.digit(c, 10))
            else -> append(c)
        }
    }.trim()

    fun isShortCode(raw: String): Boolean {
        val t = raw.trim()
        return t.length in 3..6 && t.all { it.isDigit() }
    }

    /** Whether a reply can be sent to this address (alphanumeric bank/brand headers cannot receive SMS). */
    fun canReply(raw: String): Boolean = isPhoneNumber(raw) || isShortCode(raw)

    /**
     * The key that groups messages into one conversation.
     * "+91 90000 00001" and "09000000001" become "9000000001";
     * "VM-HDFCBK-S" and "AX-HDFCBK" both become "HDFCBK".
     */
    fun threadKey(raw: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return "UNKNOWN"
        if (isPhoneNumber(t)) {
            val digits = t.filter { it.isDigit() }
            return if (digits.length > 10) digits.takeLast(10) else digits
        }
        if (t.all { it.isDigit() }) return t
        val upper = t.uppercase()
        dltRegex.matchEntire(upper)?.let { return it.groupValues[1] }
        return whitespace.replace(upper, " ")
    }

    /** DLT type suffix ('P', 'S', 'T', 'G') or null. */
    fun dltSuffix(raw: String): Char? =
        dltRegex.matchEntire(raw.trim().uppercase())?.groupValues?.get(2)?.firstOrNull()

    /**
     * Identity of one message for duplicate detection. The same SMS imported twice
     * (from the phone and from a backup file) produces the same key.
     */
    fun dedupKey(threadKey: String, date: Long, incoming: Boolean, body: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(body.toByteArray(Charsets.UTF_8))
        val hash = digest.take(12).joinToString("") { "%02x".format(it) }
        return "$threadKey|$date|${if (incoming) "i" else "o"}|$hash"
    }
}
