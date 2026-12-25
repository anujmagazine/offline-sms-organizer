package org.newsms.organizer.core

/**
 * Finds one-time passwords in SMS text, fully offline.
 *
 * A message counts as an OTP only when it contains an OTP keyword AND a 4–8 digit code
 * that is not an amount, a masked account number, a date or a phone number.
 */
object OtpExtractor {
    private val keyword = Regex(
        "(?i)\\b(otp|one[ -]?time[ -]?pass(word|code)?|verification code|verification|verify|passcode|" +
            "security code|login code|log-in code|auth(entication)? code|access code|confirmation code|" +
            "2fa|code is|is your code|your code|whatsapp( business)? code)\\b"
    )
    // Keyword used only in a warning ("never share your OTP") does not by itself make a code.
    private val warningBefore = Regex("(?i)(share|sharing|disclose)\\s+(your\\s+|the\\s+|this\\s+|any\\s+)?$")
    private val googleStyle = Regex("\\b[A-Z]-(\\d{4,8})\\b")
    private val candidate = Regex("(?<![\\d.,/])\\d{4,8}(?!\\d|/-|[.,/:\\-]\\d)")
    private val currencyBefore = Regex("(?i)(rs\\.?|inr|₹|\\$|usd|amt|amount|of)\\s*:?\\s*$")
    private val accountBefore = Regex("(?i)(x|\\*|a/c|a/c no\\.?|acct|account|card|ending|ending with|no\\.|ref|ref no\\.?|id)\\s*:?\\s*$")
    private val codeNumberBefore = Regex("(?i)(otp|code|password)\\s*(no\\.?|number)\\s*:?\\s*$")
    private val phoneBefore = Regex("(?i)(call|contact|helpline|dial|whatsapp|tel|toll ?free|sms|customer care)\\W*$")
    private val unitAfter = Regex("(?i)^\\s*(rs|inr|/-|%|hrs|mins?|days?|pm|am)\\b")
    private val goodBefore = Regex("(?i)(is|:|-|=)\\s*$")

    /** Codes shown in two halves, such as "Your code: 123-456". Only right after the words, never a PIN (postal) or offer code. */
    private val split = Regex(
        "(?i)(?<!pin |zip |postal |promo |coupon |offer |voucher )(?:otp|code|password|passcode)(?: is)?\\s*(?::|=)?\\s*(\\d{3})[- ](\\d{3})(?![\\d]|[- ,./]\\d)"
    )

    /** Real SMS are far shorter. A picture message can carry pages of text, and checking all of it would stall the phone. */
    const val MAX_CHECKED = 10_000

    fun extract(text: String): String? {
        val body = text.take(MAX_CHECKED)
        val keywordRanges = keyword.findAll(body)
            .filterNot { warningBefore.containsMatchIn(body.substring(maxOf(0, it.range.first - 30), it.range.first)) }
            .map { it.range }
            .toList()
        if (keywordRanges.isEmpty()) return null

        googleStyle.find(body)?.let { return it.groupValues[1] }

        var best: String? = null
        var bestScore = Int.MAX_VALUE
        for (m in candidate.findAll(body)) {
            val start = m.range.first
            val end = m.range.last
            // Dates like 08-12-2026 or 08/12/2026
            if (start >= 2 && body[start - 1] in "-/" && body[start - 2].isDigit()) continue
            val before = body.substring(maxOf(0, start - 16), start)
            if (currencyBefore.containsMatchIn(before)) continue
            if (accountBefore.containsMatchIn(before) && !codeNumberBefore.containsMatchIn(before)) continue
            if (phoneBefore.containsMatchIn(before)) continue
            val after = body.substring(end + 1, minOf(body.length, end + 8))
            if (unitAfter.containsMatchIn(after)) continue

            val distance = keywordRanges.minOf { r ->
                when {
                    r.last < start -> start - r.last
                    r.first > end -> r.first - end
                    else -> 0
                }
            }
            if (distance > 80) continue
            var score = distance
            if (goodBefore.containsMatchIn(before)) score -= 5
            if (score < bestScore) {
                bestScore = score
                best = m.value
            }
        }
        return best ?: split.findAll(body).firstOrNull { !warningBefore.containsMatchIn(body.substring(maxOf(0, it.range.first - 30), it.range.first)) }
            ?.let { it.groupValues[1] + it.groupValues[2] }
    }
}
