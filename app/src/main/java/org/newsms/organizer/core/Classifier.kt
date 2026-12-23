package org.newsms.organizer.core

/**
 * Sorts a message into Personal / Transactions / OTP / Promotions / Spam using offline rules.
 *
 * Signals used, strongest first:
 *  1. The user's own choice for the sender (blocked, or a chosen category).
 *  2. An OTP code in the message.
 *  3. The Indian DLT header suffix (-P promotional, -S service, -T transactional, -G government).
 *  4. Clear scams (see [ScamCheck]) from unregistered senders go to Spam.
 *  5. Keyword scores for transactions, promotions and spam.
 */
object Classifier {
    data class Result(val category: Category, val otp: String?)

    private val strongTx = Regex(
        "(?i)\\b(debited|credited|withdrawn|txn|transaction|a/c|acct|avl\\.? bal|available balance|balance|upi|imps|neft|rtgs|" +
            "spent|purchase|payment|paid|received|refund|emi|statement|due|bill|invoice|policy|premium|order|shipped|" +
            "dispatched|delivered|out for delivery|booking|booked|pnr|ticket|appointment|recharge successful|" +
            "recharged|e-?mandate|autopay|auto-debit|salary|deposit|loan account|credit card|debit card)\\b"
    )
    private val amount = Regex("(?i)(rs\\.?|inr|₹)\\s?[\\d,]+")
    private val promo = Regex(
        "(?i)(\\d+\\s?%\\s?off|\\boffers?\\b|\\bsale\\b|discount|cashback|\\bdeals?\\b|coupon|\\bfree\\b|hurry|limited (time|period)|" +
            "shop now|buy now|\\bbuy\\b|exclusive|voucher|lowest|price drop|apply now|pre-?approved|loan (of|up ?to)|" +
            "click|download|install|t&c|\\btnc\\b|\\bwin\\b|\\bwon\\b|congratulations|reward|unsubscribe|to stop|opt.?out|" +
            "https?://|\\bvisit\\b|grab|save up to|flat \\d+|best price|subscribe)"
    )
    private val spam = Regex(
        "(?i)(lottery|jackpot|you have won|you've won|prize|claim (your|now)|kyc.{0,30}(suspend|block|expire|update|pending)|" +
            "account.{0,20}(blocked|suspended|will be closed)|pan.{0,15}(update|link)|electricity.{0,50}(disconnect|cut)|" +
            "work from home|part.?time job|earn rs|daily income|earn ₹|loan approved|bit\\.ly|tinyurl|t\\.me/|wa\\.me/|\\.apk\\b)"
    )
    private val link = Regex("(?i)(https?://|www\\.|bit\\.ly|tinyurl)")

    fun classify(address: String, body: String, incoming: Boolean, rule: SenderRule?): Result {
        if (rule?.blocked == true) return Result(Category.SPAM, null)

        val otp = if (incoming) OtpExtractor.extract(body) else null
        if (otp != null) return Result(Category.OTP, otp)

        rule?.category?.let { return Result(it, null) }

        // Clear scams from senders that aren't registered businesses go to Spam (no notification).
        // They are only moved, never deleted, and still show their warning there.
        if (incoming && ScamCheck.senderKind(address) != ScamCheck.SenderKind.REGISTERED &&
            ScamCheck.check(address, body)?.level == ScamCheck.Level.DANGER
        ) return Result(Category.SPAM, null)

        if (!incoming) {
            return Result(if (Address.isPhoneNumber(address)) Category.PERSONAL else Category.TRANSACTIONS, null)
        }

        val txScore = strongTx.findAll(body).count() * 2 + (if (amount.containsMatchIn(body)) 1 else 0)
        val promoScore = promo.findAll(body).count()

        if (!Address.isPhoneNumber(address)) {
            // Business sender (bank, shop, service, short code)
            return when (Address.dltSuffix(address)) {
                'P' -> Result(Category.PROMOTIONS, null)
                'G' -> Result(Category.TRANSACTIONS, null)
                else -> when {
                    txScore > 0 && txScore >= promoScore -> Result(Category.TRANSACTIONS, null)
                    promoScore > 0 -> Result(Category.PROMOTIONS, null)
                    else -> Result(Category.TRANSACTIONS, null) // service updates
                }
            }
        }

        // Ordinary phone number
        val spamScore = spam.findAll(body).count()
        if (spamScore >= 2 || (spamScore >= 1 && link.containsMatchIn(body))) return Result(Category.SPAM, null)
        if (promoScore >= 3) return Result(Category.PROMOTIONS, null)
        return Result(Category.PERSONAL, null)
    }
}
