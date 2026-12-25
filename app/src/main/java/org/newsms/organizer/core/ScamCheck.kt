package org.newsms.organizer.core

/**
 * Offline scam warnings for incoming SMS, tuned for Indian scam patterns.
 *
 * Everything here looks only at the message itself (sender and text). Nothing is looked up online,
 * so it can miss a scam or warn about a genuine message: it is a helper, not a guarantee.
 */
object ScamCheck {

    enum class Level { CAUTION, DANGER }

    data class Result(val level: Level, val reasons: List<String>)

    /** A web address found in a message, with its real website and anything risky about it. */
    enum class Risk { APP_FILE, NUMBER_ADDRESS, SHORT_LINK, CHAT_LINK, ODD_ENDING, FAKE_BRAND, HIDDEN_HOST, LOOKALIKE }

    data class Link(val start: Int, val end: Int, val text: String, val host: String, val kinds: Map<Risk, String>) {
        val risky get() = kinds.isNotEmpty()
        val risks: List<String> get() = kinds.values.toList()
        /** Address to open. The scheme is lower-cased ("HTTPS://" would match no browser). */
        val url: String get() = (if (text.contains("://")) text.substringBefore("://").lowercase() + "://" + text.substringAfter("://")
            else "https://$text").replace('\\', '/') // what browsers do with it, so the address checked is the address opened
    }

    // ---------- Links ----------

    private const val TLDS = "com|in|co\\.in|net|org|ly|me|gl|xyz|top|click|live|icu|buzz|shop|online|site|info|cc|tk|ml|ga|cf|gq|" +
        "link|app|io|sbi|vip|cyou|rest|biz|pw|ws|to|gd|at|id|gov\\.in|nic\\.in|bank\\.in"
    // Bounded repeats on purpose: an unbounded repeated group overflows the stack on a long "a.a.a.a…" message,
    // which a stranger could send to crash the app.
    private val linkRegex = Regex(
        "(?i)(?<![@\\w.])((?:https?://|www\\.)[^\\s<>\"]+|(?:[a-z0-9-]{1,63}\\.){1,8}(?:$TLDS)(?![a-z0-9-])(?:[/?#][^\\s<>\"]*)?)"
    )
    private val headerLike = Regex("^[A-Za-z]{2}-[A-Za-z0-9]{2,}$")
    /** 192.0.2.1, and the odd ways of writing it that browsers also accept (0x7f.1, 3221225985). */
    private val ipHost = Regex("^(.+\\.)?(\\d+|0x[0-9a-f]*)$")
    private val bareNumberHost = Regex("^(\\d{8,10}|0x[0-9a-f]{7,8})$")
    private val appFile = Regex("\\.(apk|apks|apkm|xapk)(?![a-z0-9])")
    /** Only Indian government bodies and licensed banks can get these. */
    private val restrictedEndings = listOf("gov.in", "nic.in", "bank.in")

    private val shorteners = setOf(
        "bit.ly", "tinyurl.com", "cutt.ly", "is.gd", "rb.gy", "t.ly", "shorturl.at", "goo.gl", "ow.ly", "tiny.cc",
        "rebrand.ly", "s.id", "v.gd", "shorte.st", "bitly.com", "tny.im", "clck.ru", "u.to", "qr.ae",
    )
    private val chatLinks = setOf("t.me", "wa.me", "telegram.me", "chat.whatsapp.com")
    private val oddTlds = setOf(
        "xyz", "top", "click", "live", "icu", "buzz", "shop", "online", "site", "cc", "tk", "ml", "ga", "cf", "gq",
        "vip", "cyou", "rest", "pw", "ws", "biz", "link",
    )

    /** Brand names scammers copy in web addresses, with the brand's real websites. */
    private val brands: Map<String, List<String>> = mapOf(
        "sbi" to listOf("sbi.co.in", "onlinesbi.sbi", "sbi.bank.in", "sbicard.com", "yonosbi.sbi", "sbilife.co.in", "sbigeneral.in", "sbimf.com"),
        "hdfc" to listOf("hdfcbank.com", "hdfc.bank.in", "hdfclife.com", "hdfcergo.com", "hdfcsec.com", "hdfcfund.com"),
        "icici" to listOf("icicibank.com", "icici.bank.in", "iciciprulife.com", "icicilombard.com", "icicidirect.com", "icicipruamc.com"),
        "axis" to listOf("axisbank.com", "axis.bank.in", "axismf.com", "axisdirect.in"),
        "kotak" to listOf("kotak.com", "kotak.bank.in", "kotaksecurities.com", "kotakmf.com"),
        "paytm" to listOf("paytm.com", "paytm.me"),
        "phonepe" to listOf("phonepe.com"),
        "amazon" to listOf("amazon.in", "amazon.com", "amzn.in", "amzn.to"),
        "flipkart" to listOf("flipkart.com", "fkrt.it", "fkrt.co"),
        "indiapost" to listOf("indiapost.gov.in"),
        "incometax" to listOf("incometax.gov.in"),
        "epfo" to listOf("epfindia.gov.in"),
        "uidai" to listOf("uidai.gov.in"),
        "aadhaar" to listOf("uidai.gov.in"),
        "npci" to listOf("npci.org.in"),
        "fastag" to listOf("ihmcl.co.in", "npci.org.in"),
        "challan" to listOf("parivahan.gov.in"),
        "parivahan" to listOf("parivahan.gov.in"),
        "airtel" to listOf("airtel.in", "airtel.com", "i.airtel.in"),
        "jio" to listOf("jio.com", "jiomart.com", "jiohotstar.com", "jiosaavn.com"),
        "bescom" to listOf("bescom.co.in", "bescom.karnataka.gov.in"),
        "tatapower" to listOf("tatapower.com"),
        "bsnl" to listOf("bsnl.co.in"),
    )

    fun links(body: String): List<Link> = linkRegex.findAll(body.take(OtpExtractor.MAX_CHECKED)).mapNotNull { m ->
        var text = m.value
        while (text.isNotEmpty() && text.last() in ".,;:!?)]}'\"") text = text.dropLast(1)
        val host = hostOf(text) ?: return@mapNotNull null
        Link(m.range.first, m.range.first + text.length, text, host, linkRisks(text, host))
    }.toList()

    /** The part that names the website, with anything before an @. Browsers read "\" as "/", so it ends there too. */
    private fun authorityOf(text: String): String =
        text.substringAfter("://", text).substringBefore('/').substringBefore('\\').substringBefore('?').substringBefore('#')

    private fun hostOf(text: String): String? {
        val host = authorityOf(text).substringAfterLast('@').substringBefore(':').lowercase().removePrefix("www.").trimEnd('.')
        return host.takeIf { it.contains('.') && it.length >= 4 || bareNumberHost.matches(it) }
    }

    private fun isOrUnder(host: String, domain: String) = host == domain || host.endsWith(".$domain")

    private fun linkRisks(text: String, host: String): Map<Risk, String> = buildMap {
        fun add(kind: Risk, why: String) { put(kind, why) }
        val authority = authorityOf(text)
        val path = text.substringAfter("://", text).drop(authority.length)
        val decoded = runCatching { java.net.URLDecoder.decode(path, "UTF-8") }.getOrDefault(path).lowercase()
        if (appFile.containsMatchIn(decoded)) add(Risk.APP_FILE, "It downloads an app file (.apk). Installing apps from SMS links can let fraudsters read your OTPs.")
        if ('@' in authority) add(Risk.HIDDEN_HOST, "The real website is $host. The part before the @ is only there to fool you.")
        else if ('\\' in text || '%' in host) add(Risk.HIDDEN_HOST, "It's written in an odd way to disguise the real website, which is $host.")
        if (host.any { it.code > 127 } || host.split('.').any { it.startsWith("xn--") })
            add(Risk.LOOKALIKE, "The website name uses look-alike letters from another alphabet, a trick to copy real websites.")
        if (ipHost.matches(host)) add(Risk.NUMBER_ADDRESS, "It's a bare number address, not a real website name.")
        if (shorteners.any { isOrUnder(host, it) }) add(Risk.SHORT_LINK, "It's a short link that hides the real website.")
        if (chatLinks.any { isOrUnder(host, it) }) add(Risk.CHAT_LINK, "It opens a Telegram or WhatsApp chat with a stranger.")
        if (host.substringAfterLast('.') in oddTlds) add(Risk.ODD_ENDING, "The website ending (.${host.substringAfterLast('.')}) is popular with scam sites.")
        val flat = host.replace("-", "").replace(".", "")
        // A brand's own site may name another one: fastag.hdfcbank.com is genuine.
        val genuine = restrictedEndings.any { host.endsWith(".$it") } || brands.values.any { sites -> sites.any { isOrUnder(host, it) } }
        if (!genuine) for (brand in brands.keys) {
            if (brand in flat) {
                add(Risk.FAKE_BRAND, "It mentions ${brand.uppercase()} but isn't ${brand.uppercase()}'s real website.")
                break
            }
        }
    }

    // ---------- Message text ----------

    /** Pretends to be a bank, government office or utility. */
    private val impersonation = Regex(
        "(?i)(dear (customer|user|consumer|sir|madam|card ?holder)|\\bkyc\\b|pan ?card|\\bpan\\b.{0,15}(update|link|verify)|aadhaa?r|" +
            "net ?banking|your (sbi|hdfc|icici|axis|kotak|pnb|bob|canara|bank) |bank account|a/c|credit card|debit card|" +
            "electricity|power (supply|connection)|fastag|e-?challan|traffic challan|india ?post|customs|" +
            "income ?tax|reward points|\\bepfo?\\b|\\bpf\\b|\\bsim\\b.{0,20}(block|deactivat)|trai|cyber ?cell|police)"
    )

    /** Words that are normal between friends but, with a link from a stranger, often mean a delivery or refund scam. */
    private val deliveryOrRefund = Regex("(?i)(courier|parcel|package|shipment|delivery|refund|cashback)")

    /** Pressure to act now. */
    private val urgency = Regex(
        "(?i)(today|tonight|immediately|urgent|within \\d+ ?(hours?|hrs?|mins?|minutes|days?)|24 ?hrs|\\bnow\\b|asap|" +
            "(will be|has been|is|are|get) (blocked|suspended|deactivated|disconnected|closed|frozen|cancell?ed|expired?)|" +
            "\\b(blocked|suspended|deactivated|disconnected)\\b|expir(e|es|ing|y)|last (date|day|chance|reminder)|final (notice|warning)|" +
            "legal action|penalty|fine of|arrest|avoid (disconnection|blocking|suspension))"
    )

    /** Asks you for an OTP, PIN, CVV or password (but not "never share your OTP"). */
    private val asksSecret = Regex(
        "(?i)\\b(share|send|tell|forward|give|reply with|provide|read out)\\s+(me |us |the |your |that |this |back |received ){0,6}" +
            "(otp|one.?time password|verification code|security code|pin|upi pin|mpin|cvv|password)\\b"
    )
    private val negation = Regex("(?i)(never|not|don'?t|n't|no one|nobody|anyone)\\W[^.!?]{0,20}$")

    /** True if the text asks for a secret, ignoring warnings such as "never share your OTP" or "advised not to share". */
    private fun asksForSecret(body: String): Boolean = asksSecret.findAll(body).any { m ->
        !negation.containsMatchIn(body.substring(maxOf(0, m.range.first - 30), m.range.first))
    }
    private val otpByMistake = Regex("(?i)(otp|code).{0,40}(by mistake|wrongly|accidentally|galti se)")
    private val pinToReceive = Regex("(?i)(enter|use|type)\\s.{0,20}\\b(upi )?pin\\b.{0,30}(receive|get|claim|accept|credit)")

    /** Prizes, easy money and job offers. */
    private val tooGood = Regex(
        "(?i)(you('ve| have)? won|lottery|jackpot|lucky draw|claim (your|now|the)|prize money|" +
            "part.?time job|work from home|earn (rs\\.?|₹|inr)\\s?[\\d,]+|daily (income|earning)|per day (income|earning)|" +
            "(points?|rewards?).{0,40}(expir|redeem)|redeem.{0,30}points|cash ?prize|kbc)"
    )

    private val strongScam = Regex(
        "(?i)(kyc.{0,40}(suspend|block|expire|update|pending)|account.{0,25}(will be )?(blocked|suspended|closed|deactivated)|" +
            "pan.{0,20}(update|link).{0,40}(block|suspend|today)|electricity.{0,80}(disconnect|cut)|power.{0,40}(disconnect|cut) (tonight|today))"
    )

    /** How the sender looks: a registered Indian business header, a short code, or an ordinary phone number. */
    enum class SenderKind { REGISTERED, SHORT_CODE, PHONE, FOREIGN_PHONE, OTHER }

    fun senderKind(address: String): SenderKind {
        val a = address.trim()
        if (Address.isShortCode(a)) return SenderKind.SHORT_CODE
        if (Address.isPhoneNumber(a)) {
            val digits = a.filter { it.isDigit() }
            val foreign = a.startsWith("+") && !digits.startsWith("91") ||
                a.startsWith("00") && !digits.startsWith("0091")
            return if (foreign) SenderKind.FOREIGN_PHONE else SenderKind.PHONE
        }
        if (Address.dltSuffix(a) != null || headerLike.matches(a)) return SenderKind.REGISTERED
        return SenderKind.OTHER
    }

    /** Short label for the conversation header, e.g. "Registered sender · Transactional". Null for people. */
    fun senderLabel(address: String): String? = when (senderKind(address)) {
        SenderKind.REGISTERED -> "Registered sender" + when (Address.dltSuffix(address)) {
            'T' -> " · Transactional"
            'S' -> " · Service"
            'P' -> " · Promotional"
            'G' -> " · Government"
            else -> ""
        }
        SenderKind.FOREIGN_PHONE -> "Number from outside India"
        else -> null
    }

    /** Checks one incoming message. Null when nothing looks wrong. */
    fun check(address: String, text: String, incoming: Boolean = true): Result? {
        val body = text.take(OtpExtractor.MAX_CHECKED)
        if (!incoming || body.isBlank()) return null
        val kind = senderKind(address)
        val fromPerson = kind == SenderKind.PHONE || kind == SenderKind.FOREIGN_PHONE
        val registered = kind == SenderKind.REGISTERED
        val found = links(body)
        val apk = found.any { Risk.APP_FILE in it.kinds }
        val fakeSite = found.any { k -> listOf(Risk.FAKE_BRAND, Risk.NUMBER_ADDRESS, Risk.HIDDEN_HOST, Risk.LOOKALIKE).any { it in k.kinds } }
        val hiddenLink = found.any { it.risky }
        val pretends = impersonation.containsMatchIn(body)
        val pretendsWithLink = found.isNotEmpty() && (pretends || deliveryOrRefund.containsMatchIn(body))
        val rushed = urgency.containsMatchIn(body)
        val secret = asksForSecret(body) || otpByMistake.containsMatchIn(body)
        val pinTrick = pinToReceive.containsMatchIn(body)
        val prize = tooGood.containsMatchIn(body)

        var danger = false
        val reasons = mutableListOf<String>()
        fun because(reason: String, isDanger: Boolean) { reasons += reason; if (isDanger) danger = true }

        if (apk) because("It asks you to install an app from a link. Real banks and government offices never do this by SMS.", true)
        if (pinTrick) because("It asks for your PIN to receive money. You never need a PIN to receive money; a PIN only ever sends money.", true)
        if (secret) because("It asks you to share a code, PIN or password. Never share these, not even with someone who says they're from your bank.", true)
        if (fakeSite) because("A link in it pretends to be a well-known company's website.", registered.not() || pretends)
        if (fromPerson && strongScam.containsMatchIn(body)) {
            because("It threatens to block an account or cut your power, but comes from an ordinary mobile number. Real banks and power companies use registered sender names.", true)
        } else if (fromPerson && (pretendsWithLink || pretends && rushed)) {
            because("It claims to be from a bank, office or company, but comes from an ordinary mobile number. Real ones use registered sender names like \"VM-HDFCBK-S\".", pretendsWithLink)
        }
        if (!registered && prize) because("It promises a prize, reward or easy money. These offers are a common trick to get your bank details.", false)
        if (!registered && hiddenLink && !fakeSite && !apk) because("It has a risky-looking link. Tap the link to see why before opening it.", false)
        if (kind == SenderKind.FOREIGN_PHONE && found.isNotEmpty()) because("It comes from a number outside India and has a link.", false)

        if (reasons.isEmpty()) return null
        // Three separate warning signs together are as good as one clear sign.
        if (reasons.distinct().size >= 3) danger = true
        return Result(if (danger) Level.DANGER else Level.CAUTION, reasons.distinct())
    }
}
