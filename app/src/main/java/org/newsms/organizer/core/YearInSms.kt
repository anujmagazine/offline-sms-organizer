package org.newsms.organizer.core

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** One message, with only what the yearly summary needs. */
data class YearRow(
    val threadKey: String, val address: String, val body: String, val date: Long,
    val incoming: Boolean, val category: Category, val otp: String?,
)

/** What may appear in the shared picture: counts, a date and a title. Deliberately has no field for a name. */
data class YearShare(
    val year: Int, val received: Int, val otps: Int, val scams: Int,
    val busiestDay: LocalDate?, val busiestCount: Int, val topAdvertCount: Int, val title: String, val emoji: String,
)

/** "Your year in SMS": the hidden yearly summary, worked out on the phone. */
data class YearInSms(
    val year: Int,
    val received: Int,
    val sent: Int,
    val otps: Int,
    /** Digits in all those codes put together. */
    val otpDigits: Int,
    val scams: Int,
    val fromPeople: Int,
    val adverts: Int,
    val busiestDay: LocalDate?,
    val busiestCount: Int,
    /** Sender address of the advertiser with the most messages. Shown in the app only. */
    val topAdvertiser: String?,
    val topAdvertCount: Int,
) {
    val enough: Boolean get() = received >= MIN_MESSAGES
    val peoplePercent: Int get() = if (received == 0) 0 else Math.round(fromPeople * 100f / received)

    private val persona: Pair<String, String>
        get() = when {
            fromPeople * 10 >= received * 4 -> "People Person" to "💬"
            otps * 4 >= received -> "OTP Collector" to "🔑"
            scams >= 25 -> "Scam Dodger" to "🛡️"
            adverts * 2 >= received -> "Deal Magnet" to "🧲"
            else -> "Inbox All-Rounder" to "🎯"
        }
    val title: String get() = persona.first
    val emoji: String get() = persona.second

    fun forSharing() = YearShare(year, received, otps, scams, busiestDay, busiestCount, topAdvertCount, title, emoji)

    companion object {
        const val MIN_MESSAGES = 20

        /** In January people look back at the year that just ended. */
        fun defaultYear(today: LocalDate): Int = if (today.monthValue == 1) today.year - 1 else today.year

        fun range(year: Int, zone: ZoneId): LongRange =
            LocalDate.of(year, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli() until
                LocalDate.of(year + 1, 1, 1).atStartOfDay(zone).toInstant().toEpochMilli()

        fun compute(year: Int, rows: Sequence<YearRow>, zone: ZoneId = ZoneId.systemDefault()): YearInSms {
            val range = range(year, zone)
            var received = 0; var sent = 0; var otps = 0; var digits = 0; var scams = 0; var people = 0; var adverts = 0
            val days = HashMap<LocalDate, Int>()
            val senders = HashMap<String, Int>()
            val names = HashMap<String, String>()
            for (r in rows) {
                if (r.date !in range) continue
                if (!r.incoming) { sent++; continue }
                received++
                days.merge(Instant.ofEpochMilli(r.date).atZone(zone).toLocalDate(), 1, Int::plus)
                when (r.category) {
                    Category.OTP -> { otps++; digits += r.otp?.length ?: 0 }
                    Category.PERSONAL -> people++
                    Category.PROMOTIONS -> {
                        adverts++
                        senders.merge(r.threadKey, 1, Int::plus)
                        names[r.threadKey] = r.address
                    }
                    else -> {}
                }
                if (!r.address.contains(',') && ScamCheck.check(r.address, r.body)?.level == ScamCheck.Level.DANGER) scams++
            }
            val busiest = days.entries.sortedWith(compareByDescending<Map.Entry<LocalDate, Int>> { it.value }.thenBy { it.key }).firstOrNull()
            val top = senders.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).firstOrNull()
            return YearInSms(
                year, received, sent, otps, digits, scams, people, adverts,
                busiest?.key, busiest?.value ?: 0, top?.let { names[it.key] }, top?.value ?: 0,
            )
        }

        /** 1,23,456 (Indian digit grouping). */
        fun number(n: Int): String = MoneyMath.format(n * 100L).removePrefix("₹")
    }
}
