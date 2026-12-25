package org.newsms.organizer.core

import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** What a bank or biller SMS says about money. */
enum class MoneyKind(val code: Int) {
    DEBIT(1),            // money went out: card spend, UPI payment, ATM withdrawal
    CREDIT(2),           // money came in: salary, refund, UPI received
    BILL(3),             // a bill or card statement with a due date
    PAYMENT_RECEIVED(4), // a biller confirming it received your payment
    TRANSFER(5);         // paying your own credit card bill: not counted as spending (the card spends already were)

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code }
    }
}

data class MoneyInfo(
    val kind: MoneyKind,
    val amountPaise: Long?,
    /** Last digits of the account or card, e.g. "1234". Never the full number. */
    val account: String?,
    /** "card", "upi" or "account". */
    val channel: String?,
    val merchant: String?,
    val billType: String?,
    /** Due date as days since 1970-01-01 (LocalDate.toEpochDay). */
    val dueEpochDay: Long?,
)

/**
 * Reads amounts, accounts, merchants and due dates from Indian bank and biller SMS.
 * Works entirely on the phone. Best effort: unknown formats are skipped, not guessed.
 */
object MoneyParser {
    /** Bump when parsing changes, so stored results are rebuilt. */
    const val VERSION = 4

    private val I = RegexOption.IGNORE_CASE

    private val amountRe = Regex("""(?:\brs\.?|\binr|₹)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""", I)
    private val amountVerbRe = Regex("""\b(?:debited|credited) (?:by|with|for)\s+([0-9][0-9,]*(?:\.[0-9]{1,2})?)\b""", I)
    private val amountAfterRe = Regex("""\b([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(?:inr|rs)\b""", I)
    private val notTxnAmountRe = Regex("""bal|avl|available|limit|outstanding|o/s|\bmin\b|minimum""", I)
    private val minAmountRe = Regex("""\bmin\b|minimum""", I)

    private val debitRe = Regex(
        """\b(debited|debit of|spent|paid|sent|withdrawn|withdrawal|purchase|charged|deducted|txn of|transaction of|used (?:at|for|on)|dr)\b""", I
    )
    private val creditRe = Regex("""\b(credited|credit of|received|deposited|refunded|refund|cr)\b""", I)
    private val notDoneRe = Regex(
        """will be (?:debited|credited|deducted|charged)|to be (?:debited|credited)|\brequest(?:ed|s)?\b|\bfailed\b|\bdeclined\b|""" +
            """unsuccessful|could not|insufficient|\breversed\b|reversal|cancell?ed|mandate|auto-?pay (?:is )?(?:set|registered|scheduled)|""" +
            """standing instruction|pre-?approved|\beligible\b|\boffers?\b|apply now|\bwin\b|cashback of up ?to|\bup ?to\s*(?:rs|inr|₹)""", I
    )
    private val transferRe = Regex(
        """towards (?:your )?(?:\w+ )?credit card|credit card (?:bill )?payment|card bill payment|\bcc (?:bill )?payment|self transfer|to (?:your )?own a/?c""", I
    )

    private val ackRe = Regex(
        """thank(?:s| you) for (?:making |your |the ){0,4}payment|""" +
            """payment (?:of\s*(?:rs\.?|inr|₹)?\s*[0-9][0-9,.]*\s*)?(?:has been |is |was )?(?:received|credited|successful|processed)\b.{0,40}?\b(?:towards|against|for|on your|to your)\b|""" +
            """received (?:your |a )?payment (?:of\s*(?:rs\.?|inr|₹)?\s*[0-9][0-9,.]*\s*)?(?:towards|against|for)\b""", I
    )
    private val weakAckRe = Regex("""payment received""", I)
    private val billContextRe = Regex(
        """card|\bbill|loan|\bemi\b|premium|policy|consumer|connection|outstanding|\bdue\b|recharge|postpaid|broadband|electricity""", I
    )
    private val dueKeyRe = Regex("""\bdue\b|\bpay(?:able)? (?:by|before|on or before)\b|last date""", I)
    private val billAmountKeyRe = Regex(
        """total (?:amount|amt)\.?\s*due|amount due|amt\.? due|total due|bill amount|bill amt|bill of|amount of|premium of|emi of|due amount|total outstanding""", I
    )

    private val maskedAcctRe = Regex("""(?<![a-z])[x*]+[\s-]?(\d{3,6})\b""", I)
    private val endingAcctRe = Regex("""ending\s*(?:with\s*|in\s*)?[x*]*(\d{4})\b""", I)
    private val plainAcctRe = Regex("""\b(?:a/c|acct|account|card)\s*(?:no\.?|number|num)?\s*[\:.]?\s*(\d{4,})\b""", I)
    private val upiRe = Regex("""\bupi\b|\bvpa\b|@[a-z]""", I)

    private const val STOP = """(?=\s+on\b|\s+via\b|\s+ref|\s+txn|\s+using|\s+avl|\s+upi\b|\s+from\b|\s+for\b|\s*\(|\s*[.,;\:]\s|\s*[.,;]?$|\s+-)"""
    private val merchantDebitRes = listOf(
        Regex("""\bat\s+([A-Za-z0-9][\w &.'*@/-]{1,40}?)$STOP""", I),
        Regex("""\bto\s+(?:vpa\s+|upi\s+)?([A-Za-z0-9][\w &.'*@/-]{1,40}?)$STOP""", I),
        Regex("""\binfo[\:\s]+([\w &.'*@/-]{2,40}?)$STOP""", I),
    )
    private val merchantCreditRes = listOf(
        Regex("""\bfrom\s+(?:vpa\s+|upi\s+)?([A-Za-z0-9][\w &.'*@/-]{1,40}?)$STOP""", I),
        Regex("""\bby\s+(?:vpa\s+)?([A-Za-z0-9][\w &.'*@/-]{1,40}?)$STOP""", I),
    )
    private val badMerchantRe = Regex(
        """^(?:your|you|a/?c|ac|acct|account|card|xx|\*|the|be|bank|beneficiary|mobile|upi|imps|neft|rtgs|ref|on|via|linked|registered)\b|^[\d\s/:.-]+$""", I
    )

    private const val MONTHS = "jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec"
    private val numDateRe = Regex("""\b(\d{1,2})[-/.](\d{1,2})[-/.](\d{4}|\d{2})\b""")
    private val isoDateRe = Regex("""\b(\d{4})-(\d{1,2})-(\d{1,2})\b""")
    private val dayMonRe = Regex("""\b(\d{1,2})(?:st|nd|rd|th)?[\s-]*($MONTHS)[a-z]*\.?(?:,?\s+(\d{4})\b|[-'](\d{4}|\d{2})\b)?""", I)
    private val monDayRe = Regex("""\b($MONTHS)[a-z]*\.?\s*(\d{1,2})(?:st|nd|rd|th)?\b(?:,?\s*(\d{4})\b)?""", I)

    private val billTypes = listOf(
        Regex("""credit card|card statement|\bcard\b.{0,40}statement|statement.{0,40}\bcard\b""", I) to "Credit card",
        Regex("""electricity|\bpower\b|bescom|msedcl|mahadiscom|tneb|tangedco|bses|tata power|adani electricity|cesc|torrent power|uppcl|kseb""", I) to "Electricity",
        Regex("""broadband|fib(?:er|re)|internet|wi-?fi|act fibernet""", I) to "Broadband",
        Regex("""postpaid|mobile bill|airtel|\bjio\b|vodafone|\bvi\b""", I) to "Mobile",
        Regex("""\bgas\b|\blpg\b|\bpng\b|cylinder""", I) to "Gas",
        Regex("""\bwater\b""", I) to "Water",
        Regex("""\bdth\b|tata play|dish tv|sun direct""", I) to "DTH",
        Regex("""insurance|premium|policy""", I) to "Insurance",
        Regex("""\bemi\b|\bloan\b""", I) to "Loan EMI",
        Regex("""\brent\b""", I) to "Rent",
    )

    private data class Amount(val start: Int, val end: Int, val paise: Long)

    fun parse(address: String, body: String, date: Long, zone: ZoneId = ZoneId.systemDefault()): MoneyInfo? {
        if (Address.isPhoneNumber(address)) return null // people, not banks
        if (OtpExtractor.extract(body) != null) return null // an OTP for a payment is not the payment
        val t = body.take(OtpExtractor.MAX_CHECKED).replace('\n', ' ').replace('\r', ' ')
        val amounts = findAmounts(t)
        val (account, acctPos) = findAccount(t)
        val channel = channelOf(t, acctPos)

        if (ackRe.containsMatchIn(t) || (weakAckRe.containsMatchIn(t) && billContextRe.containsMatchIn(t))) {
            return MoneyInfo(MoneyKind.PAYMENT_RECEIVED, firstTxnAmount(t, amounts), account, channel, null, billType(t), null)
        }

        val dueM = dueKeyRe.find(t)
        val debitM = debitRe.find(t)
        val creditM = creditRe.find(t)
        val txM = listOfNotNull(debitM, creditM).minByOrNull { it.range.first }

        if (dueM != null && (txM == null || dueM.range.first < txM.range.first)) {
            val msgDay = Instant.ofEpochMilli(date).atZone(zone).toLocalDate() /* LocalDate.ofInstant needs Android 14 */
            val due = dueDate(t, msgDay) ?: return null
            val amount = billAmount(t, amounts)
            return MoneyInfo(MoneyKind.BILL, amount, account, channel, null, billType(t) ?: "Bill", due)
        }

        if (txM == null || notDoneRe.containsMatchIn(t)) return null
        val amount = firstTxnAmount(t, amounts) ?: return null
        val isDebit = txM === debitM
        if (isDebit && transferRe.containsMatchIn(t)) {
            return MoneyInfo(MoneyKind.TRANSFER, amount, account, channel, "Credit card bill payment", null, null)
        }
        val merchant = findMerchant(t, if (isDebit) merchantDebitRes else merchantCreditRes)
        return MoneyInfo(if (isDebit) MoneyKind.DEBIT else MoneyKind.CREDIT, amount, account, channel, merchant, null, null)
    }

    private fun findAmounts(t: String): List<Amount> {
        val out = ArrayList<Amount>()
        for (m in amountRe.findAll(t)) toPaise(m.groupValues[1])?.let { out += Amount(m.range.first, m.range.last + 1, it) }
        for (re in listOf(amountAfterRe, amountVerbRe)) for (m in re.findAll(t)) {
            val g = m.groups[1]!!.range
            if (out.any { g.first < it.end && it.start < g.last + 1 }) continue
            toPaise(m.groupValues[1])?.let { out += Amount(g.first, g.last + 1, it) }
        }
        return out.sortedBy { it.start }
    }

    private fun toPaise(s: String): Long? = runCatching {
        val v = BigDecimal(s.replace(",", "").trimEnd('.'))
        val p = v.movePointRight(2).toLong()
        p.takeIf { it in 1..100_000_000_000L } // up to ₹100 crore
    }.getOrNull()

    private fun before(t: String, a: Amount, n: Int = 22) = t.substring((a.start - n).coerceAtLeast(0), a.start)

    private fun firstTxnAmount(t: String, amounts: List<Amount>): Long? =
        amounts.firstOrNull { !notTxnAmountRe.containsMatchIn(before(t, it)) }?.paise

    private fun billAmount(t: String, amounts: List<Amount>): Long? {
        billAmountKeyRe.findAll(t).forEach { k ->
            amounts.firstOrNull { it.start >= k.range.last && it.start - k.range.last <= 30 && !minAmountRe.containsMatchIn(before(t, it, 12)) }
                ?.let { return it.paise }
        }
        return amounts.firstOrNull { !minAmountRe.containsMatchIn(before(t, it)) && !Regex("bal|avl|limit", I).containsMatchIn(before(t, it)) }?.paise
    }

    private fun findAccount(t: String): Pair<String?, Int> {
        for (re in listOf(maskedAcctRe, endingAcctRe, plainAcctRe)) {
            val m = re.find(t) ?: continue
            return m.groupValues[1].takeLast(4) to m.range.first
        }
        return null to -1
    }

    private fun channelOf(t: String, acctPos: Int): String? {
        if (acctPos >= 0) {
            val near = t.substring((acctPos - 25).coerceAtLeast(0), acctPos).lowercase()
            if ("card" in near) return "card"
        } else if (Regex("""\bcard\b""", I).containsMatchIn(t)) return "card"
        if (upiRe.containsMatchIn(t)) return "upi"
        return if (acctPos >= 0) "account" else null
    }

    private fun findMerchant(t: String, res: List<Regex>): String? {
        for (re in res) {
            for (m in re.findAll(t)) {
                val name = m.groupValues[1].trim().trimEnd('.', ',', '-', '/').trim()
                if (name.length < 2 || badMerchantRe.containsMatchIn(name)) continue
                if (amountRe.containsMatchIn(name)) continue
                return name.take(32)
            }
        }
        return null
    }

    private fun billType(t: String): String? = billTypes.firstOrNull { it.first.containsMatchIn(t) }?.second

    /** Due date: a date shortly after "due" / "pay by", else the latest future date in the message. */
    private fun dueDate(t: String, msgDay: LocalDate): Long? {
        val dates = findDates(t, msgDay)
        if (dates.isEmpty()) return null
        for (k in dueKeyRe.findAll(t)) {
            dates.firstOrNull { it.first >= k.range.first && it.first - k.range.last <= 45 }?.let { return it.second.toEpochDay() }
        }
        return dates.map { it.second }.filter { !it.isBefore(msgDay) && it.isBefore(msgDay.plusDays(120)) }.maxOrNull()?.toEpochDay()
    }

    internal fun findDates(t: String, msgDay: LocalDate): List<Pair<Int, LocalDate>> {
        val out = ArrayList<Pair<Int, LocalDate>>()
        fun add(pos: Int, y: Int?, m: Int, d: Int) {
            val date = runCatching {
                if (y != null) LocalDate.of(if (y < 100) 2000 + y else y, m, d)
                else {
                    var guess = LocalDate.of(msgDay.year, m, d)
                    if (guess.isBefore(msgDay.minusDays(60))) guess = guess.plusYears(1)
                    guess
                }
            }.getOrNull() ?: return
            if (out.none { it.first == pos }) out += pos to date
        }
        isoDateRe.findAll(t).forEach { add(it.range.first, it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }
        numDateRe.findAll(t).forEach { add(it.range.first, it.groupValues[3].toInt(), it.groupValues[2].toInt(), it.groupValues[1].toInt()) }
        dayMonRe.findAll(t).forEach {
            val y = it.groupValues[3].ifEmpty { it.groupValues[4] }.toIntOrNull()
            add(it.range.first, y, monthOf(it.groupValues[2]), it.groupValues[1].toInt())
        }
        monDayRe.findAll(t).forEach { add(it.range.first, it.groupValues[3].toIntOrNull(), monthOf(it.groupValues[1]), it.groupValues[2].toInt()) }
        return out.sortedBy { it.first }
    }

    private fun monthOf(s: String) = MONTHS.split('|').indexOf(s.lowercase().take(3)) + 1
}

data class MoneyTxn(
    val messageId: Long,
    val threadKey: String,
    val address: String,
    val date: Long,
    val kind: MoneyKind,
    val amountPaise: Long,
    val account: String?,
    val channel: String?,
    val merchant: String?,
)

data class MoneyBill(
    val messageId: Long,
    val threadKey: String,
    val address: String,
    val date: Long,
    val amountPaise: Long?,
    val billType: String,
    val dueEpochDay: Long,
    val account: String?,
    val paid: Boolean = false,
)

data class MoneySummary(
    val spentPaise: Long,
    val receivedPaise: Long,
    /** Newest first, duplicates removed. */
    val txns: List<MoneyTxn>,
    val byAccount: List<Pair<String, Long>>,
    val topPlaces: List<Pair<String, Long>>,
) {
    companion object {
        val EMPTY = MoneySummary(0, 0, emptyList(), emptyList(), emptyList())
    }
}

object MoneyMath {
    private const val SAME_TXN_WINDOW_MS = 15 * 60_000L

    /**
     * Banks often send two SMS for one payment (for example the card SMS and a UPI SMS).
     * Treat same kind + same amount within 15 minutes, on the same or an unknown account, as one.
     */
    fun dedupe(txns: List<MoneyTxn>): List<MoneyTxn> {
        val kept = ArrayList<MoneyTxn>()
        for (t in txns.sortedBy { it.date }) {
            val dup = kept.asReversed().takeWhile { t.date - it.date <= SAME_TXN_WINDOW_MS }.any {
                it.kind == t.kind && it.amountPaise == t.amountPaise &&
                    (it.account == null || t.account == null || it.account == t.account)
            }
            if (!dup) kept += t
        }
        return kept
    }

    fun summarize(all: List<MoneyTxn>): MoneySummary {
        val txns = dedupe(all)
        val debits = txns.filter { it.kind == MoneyKind.DEBIT }
        val byAccount = debits.groupBy { accountLabel(it.channel, it.account) ?: "Other" }
            .map { (k, v) -> k to v.sumOf { it.amountPaise } }.sortedByDescending { it.second }
        val topPlaces = debits.filter { it.merchant != null }.groupBy { it.merchant!!.uppercase() }
            .map { (k, v) -> k to v.sumOf { it.amountPaise } }.sortedByDescending { it.second }.take(5)
        return MoneySummary(
            spentPaise = debits.sumOf { it.amountPaise },
            receivedPaise = txns.filter { it.kind == MoneyKind.CREDIT }.sumOf { it.amountPaise },
            txns = txns.sortedByDescending { it.date },
            byAccount = byAccount,
            topPlaces = topPlaces,
        )
    }

    /**
     * Bills still to pay: the latest bill per sender and account, not marked paid, with no
     * "payment received" from that sender after it, and not more than a week overdue.
     */
    fun openBills(
        bills: List<MoneyBill>,
        acks: List<Pair<String, Long>>,
        paidIds: Set<Long>,
        todayEpochDay: Long,
    ): List<MoneyBill> =
        bills.groupBy { it.threadKey to it.account }.values
            .map { group -> group.maxBy { it.date } }
            .filter { b -> b.messageId !in paidIds && acks.none { it.first == b.threadKey && it.second > b.date } }
            .filter { it.dueEpochDay >= todayEpochDay - 7 }
            .sortedBy { it.dueEpochDay }

    fun accountLabel(channel: String?, account: String?): String? = when {
        account == null -> when (channel) { "upi" -> "UPI"; "card" -> "Card"; else -> null }
        channel == "card" -> "Card ••$account"
        else -> "A/c ••$account"
    }

    /** ₹1,23,456 or ₹1,234.50 (Indian digit grouping). */
    fun format(paise: Long): String {
        val neg = paise < 0
        val abs = kotlin.math.abs(paise)
        val digits = (abs / 100).toString()
        val grouped = if (digits.length <= 3) digits else {
            val head = digits.dropLast(3)
            head.reversed().chunked(2).joinToString(",").reversed() + "," + digits.takeLast(3)
        }
        val fraction = if (abs % 100 == 0L) "" else "." + (abs % 100).toString().padStart(2, '0')
        return (if (neg) "-" else "") + "₹" + grouped + fraction
    }

    fun dueText(dueEpochDay: Long, todayEpochDay: Long): String = when (val d = dueEpochDay - todayEpochDay) {
        0L -> "due today"
        1L -> "due tomorrow"
        in 2..6 -> "due in $d days"
        -1L -> "was due yesterday"
        else -> if (d < 0) "was due ${-d} days ago" else "due " + LocalDate.ofEpochDay(dueEpochDay).let {
            "${it.dayOfMonth} ${it.month.name.take(3).lowercase().replaceFirstChar(Char::uppercase)}"
        }
    }
}
