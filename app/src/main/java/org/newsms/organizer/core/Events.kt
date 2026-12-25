package org.newsms.organizer.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

enum class EventKind(val code: Int, val label: String) {
    TRAIN(1, "Train"), FLIGHT(2, "Flight"), BUS(3, "Bus"), APPOINTMENT(4, "Appointment");

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code }
    }
}

enum class EventStatus(val code: Int) {
    BOOKED(1), CHANGED(2), CANCELLED(3);

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code } ?: BOOKED
    }
}

/** What one SMS says about a trip or appointment. Anything unclear is null, never guessed. */
data class EventInfo(
    val kind: EventKind,
    val status: EventStatus,
    /** PNR or ticket number. */
    val ref: String?,
    /** Train or flight number. */
    val number: String?,
    /** Days since 1970-01-01. */
    val day: Long?,
    /** Minutes after midnight. */
    val minute: Int?,
    val route: String?,
    /** Seats, or "Waitlisted" / "RAC". */
    val seats: String?,
    /** Who or where, for appointments. */
    val place: String?,
)

/**
 * Reads train, flight, bus and appointment details from business SMS, entirely on the phone.
 * A missed entry is better than a wrong one: messages without a clear date are skipped.
 */
object EventParser {
    /** Bump when parsing changes, so stored results are rebuilt. */
    const val VERSION = 1

    private val I = RegexOption.IGNORE_CASE

    // ---- dates and times ----
    private const val MON = "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?|aug(?:ust)?|sept?(?:ember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?"
    private const val MONTHS = "janfebmaraprmayjunjulaugsepoctnovdec"
    private val isoRe = Regex("""(?<!\d)(\d{4})-(\d{1,2})-(\d{1,2})(?!\d)""")
    private val numRe = Regex("""(?<![\d./-])(\d{1,2})([-/.])(\d{1,2})\2(\d{4}|\d{2})(?!\d)""")
    private val dayMonRe = Regex("""(?<!\d)(\d{1,2})(?:st|nd|rd|th)?[\s,-]{0,2}($MON)(?![a-z])\.?(?:[\s,'-]{0,3}(\d{4}|\d{2})(?![\d:]|\s*(?:am|pm|h)))?""", I)
    private val monDayRe = Regex("""(?<![a-z])($MON)\.?\s{0,2}(\d{1,2})(?:st|nd|rd|th)?(?![\d:])(?:,?\s{0,2}(\d{4})(?!\d))?""", I)
    private val relRe = Regex("""\b(today|tomorrow)\b""", I)
    private val weekdayBeforeRe = Regex("""\b(mon|tue|wed|thu|fri|sat|sun)[a-z]{0,6}[\s,.(-]{0,3}$""", I)

    private val timeRe = Regex(
        """(?<![\d.,/-])(?<!\d:)(?:(\d{1,2})[\:.](\d{2})(?::\d{2})?\s*([ap])\.?m\b|(\d{1,2})\s*([ap])\.?m\b|(\d{1,2}):(\d{2})(?!\d)(\s*h(?:ou)?rs)?|(\d{2})\.?(\d{2})\s*h(?:ou)?rs)""", I
    )
    private val notStartRe = Regex("""\b(?:arr(?:ival|ives?|iving)?|arvl|eta|reach(?:ing)?|report(?:ing)?|gates?|check-?\s?in|clos(?:es?|ing)|before|until|till|between|call|open)\b[^.;]{0,14}$""", I)
    private val departRe = Regex("""\b(?:dep(?:arts?|arture|arting)?|dprt|dp|etd|std)\b(?:\s*time)?\W{0,4}(?:at|is|on)?\W{0,3}$""", I)
    private val newTimeRe = Regex(
        """(?:\b(?:new|revised|updated)\b[^.;]{0,25}|\b(?:re-?scheduled|postponed|preponed|delayed|changed|moved|shifted)\b[^.;]{0,30}?\b(?:to|till|until|for)\b[^.;]{0,20}|\bnow\b[^.;]{0,25})$""", I
    )

    // ---- status ----
    private val cancelRe = Regex(
        """\b(?:has|have|is|are|was|were|been|stands|successfully|got)\s+(?:been\s+)?(?:successfully\s+)?cancell?ed\b|""" +
            """\bcancell?ed\s+(?:your|ticket|booking|pnr|successfully)\b|\bcancellation\b.{0,50}\b(?:successful|confirmed|processed)\b|""" +
            """\b(?:ticket|booking|flight|train|appointment|trip)\b.{0,25}\bcancell?ed\b|^\W{0,3}cancell?(?:ed|ation)\b""", I
    )
    private val maybeCancelRe = Regex(
        """\b(?:if|unless|partial(?:ly)?|in case|may be|can be|could be|not|will be|to be|once|when|passengers? cancell?ed|free cancellation|avoid)\b.{0,45}cancell?|cancell?ed.{0,20}\bpartial""", I
    )
    private val changeRe = Regex(
        """\b(?:re-?scheduled|postponed|preponed|delayed|running late|diverted)\b|\b(?:new|revised|updated) (?:dep\w*|time|timings?|schedule|date|flight)\b|\b(?:schedule|time|timing|date) (?:change|has changed|has been changed|is changed)\b|\bpartial(?:ly)? cancell?ed""", I
    )
    private val maybeChangeRe = Regex("""\b(?:if|can be|may be|could be|not|to be|in case)\b.{0,30}\b(?:re-?scheduled|postponed|delayed|diverted)""", I)

    // ---- what kind of event ----
    private val trainWordRe = Regex("""\b(?:trn|train|irctc|railways?|coach|chart)\b""", I)
    private val trainPnrRe = Regex("""\bPNR\b\W{0,3}(?:no\.?|number|is)?\W{0,3}(\d{3}-?\d{7})(?!\d)""", I)
    private val trainNoRe = Regex("""\b(?:trn|train)\b\W{0,3}(?:no\.?|number)?\W{0,3}(\d{5})(?!\d)""", I)
    private const val AIR = "6E|AI|IX|UK|SG|QP|I5|G8|9I|S5|EK|EY|QR|SQ|TG|MH|LH|BA|AF|KL|UL|WY|GF|SV|FZ|G9|CX|TK|VS|UA|AA|EI|ET|VN|VJ|AK|FD|D7|TR|OD"
    private val flightNoRe = Regex("""(?<![A-Za-z0-9])($AIR)[\s-]{0,3}(\d{2,4})(?![\dA-Za-z:/]|[.,]\d)""")
    private val flightWordRe = Regex("""\b(?:flights?|flt|airlines?|airways|boarding pass|web check-?\s?in|indigo|air india|akasa|spicejet|vistara)\b""", I)
    private const val codeRef = """\b(?:PNR|booking (?:ref(?:erence)?|id|no)|ticket (?:no|number)|TIN)\b\W{0,3}(?:no\.?|number|is|id)?\W{0,3}"""
    private val flightPnrRe = Regex("""(?i:$codeRef)([A-Z0-9]{6})(?![A-Za-z0-9])""")
    private val busRefRe = Regex("""(?i:$codeRef)([A-Z0-9-]{5,16})(?![A-Za-z0-9])""")
    private val busWordRe = Regex("""\bbus\b|redbus|abhibus|\b(?:ksrtc|msrtc|tsrtc|tgsrtc|apsrtc|gsrtc|rsrtc|upsrtc|kerala rtc|setc|tnstc)\b""", I)
    private val journeyRe = Regex("""\b(?:doj|journey|depart\w*|dep|boarding|pnr|ticket|tin)\b""", I)
    private val dojRe = Regex("""\b(?:doj|date of journey|journey date|travel date|dt|dated?)\b\W{0,4}$""", I)

    private val apptWordRe = Regex(
        """\b(?:appointments?|appt|consultation|sample collection|home collection|vaccination slot|service booking|(?:doctor|dr\.?) visit)\b""", I
    )
    private val apptYesRe = Regex(
        """\b(?:confirmed|booked|scheduled|re-?scheduled|postponed|preponed|fixed|reminder|remind(?:ing)?|you have|due|cancell?ed)\b|\bappointments?\b[^.]{0,60}\b(?:is )?(?:on|at|today|tomorrow)\b""", I
    )
    private val apptNoRe = Regex(
        """\bbook (?:your|an|a|now|online)\b|\bschedule (?:your|an|a) |\bmissed\b|\bfeedback\b|\bhow was\b|\brate (?:your|us)\b|\bthank(?:s| you) for (?:visiting|your visit)|\bslots? (?:are )?available|\bavailable slots?|\bget \d+% ?off|\bto (?:book|fix|get) (?:your|an|a)\b""", I
    )
    private val apptDoneRe = Regex("""\b(?:confirmed|booked|is scheduled|been scheduled|re-?scheduled|cancell?ed|reminder)\b""", I)

    // ---- details ----
    private const val NOTCODE = "PNR|TRN|DOJ|DEP|ARR|FLT|SMS|OTP|CNF|RAC|WL|AC|SL|CC|EC|GN|HRS|IST|AM|PM|NO|DP|CLS|ETD|ETA|STD|STA|RS|INR|TO|WEB|DT|FR|ID|URL|APP|THE|AND|FOR|NOT|YOUR|TIN|BUS"
    private val codeRouteRe = Regex("""(?<![A-Za-z0-9])(?!(?:$NOTCODE)\b)([A-Z]{2,5})\s{0,2}(?:-|–|→|>|/|\bto\b|\bTO\b)\s{0,2}(?!(?:$NOTCODE)\b)([A-Z]{2,5})(?![A-Za-z0-9])""")
    private val tagRouteRe = Regex("""\bFR(?:M|OM)?\W{1,3}([A-Z]{2,5})\W{1,3}TO\W{1,3}([A-Z]{2,5})\b""", I)
    private val cityRouteRe = Regex("""(?<![A-Za-z])([A-Z][a-z]{2,14}(?: [A-Z][a-z]{2,12})?)\s?(?:-|–|→|\bto\b)\s?([A-Z][a-z]{2,14}(?: [A-Z][a-z]{2,12})?)(?![a-z])""")
    private val notCityRe = Regex("""^(?:Dear|Your|Flight|Train|Bus|Mon|Tue|Wed|Thu|Fri|Sat|Sun|Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec|Web|Check|Seat|Date|Ticket|Boarding|Departure)""")
    private val coachRe = Regex("""(?<![A-Za-z0-9])((?:HA|HB|[SBAHCDEFGM])\d{1,2})[\s,/-]{1,2}(\d{1,3})(?![\d:.])""")
    private val waitRe = Regex("""\b(?:GN|RL|PQ|TQ|RS)?WL\W{0,2}\d""")
    private val racRe = Regex("""\bRAC\W{0,2}\d""")
    private val cnfRe = Regex("""\bCNF\b|\bconfirmed\b""", I)
    private val doctorRe = Regex("""\b(?:with|of|by)\s+(Dr\.?\s?[A-Z][A-Za-z]*(?:\.?\s[A-Z][A-Za-z]*){0,2})""")
    private val atRe = Regex("""\bat\s+([A-Z][\w&' ]{2,40}?)(?=\s+(?:on|at|for|is|has|with)\b|[.,;(]|$)""")

    private data class At<T>(val start: Int, val end: Int, val value: T)

    fun parse(address: String, body: String, date: Long, zone: ZoneId = ZoneId.systemDefault()): List<EventInfo> {
        if (Address.isPhoneNumber(address) || address.contains(',')) return emptyList() // businesses only
        if (body.length > 1200) return emptyList()
        if (OtpExtractor.extract(body) != null) return emptyList()
        if (ScamCheck.check(address, body)?.level == ScamCheck.Level.DANGER) return emptyList()
        val t = body.replace('\n', ' ').replace('\r', ' ')
        val msgDay = Instant.ofEpochMilli(date).atZone(zone).toLocalDate()

        val status = when {
            cancelRe.containsMatchIn(t) && !maybeCancelRe.containsMatchIn(t) -> EventStatus.CANCELLED
            changeRe.containsMatchIn(t) && !maybeChangeRe.containsMatchIn(t) -> EventStatus.CHANGED
            else -> EventStatus.BOOKED
        }
        return train(t, msgDay, status)?.let { listOf(it) }
            ?: flights(t, msgDay, status)
            ?: bus(t, msgDay, status)?.let { listOf(it) }
            ?: appointment(t, msgDay, status)?.let { listOf(it) }
            ?: emptyList()
    }

    private fun train(t: String, msgDay: LocalDate, status: EventStatus): EventInfo? {
        val pnr = trainPnrRe.find(t)?.groupValues?.get(1)?.replace("-", "")
        val no = trainNoRe.find(t)?.groupValues?.get(1)
        if (no == null && (pnr == null || !trainWordRe.containsMatchIn(t))) return null
        val day = pickDay(t, dates(t, msgDay), status, t.length)
        // A bare train number with a date, and no ticket, is usually general news about the train.
        if (pnr == null && status == EventStatus.BOOKED) return null
        val seats = coachRe.findAll(t).map { it.groupValues[1] + " " + it.groupValues[2] }.distinct().take(6).toList()
        val state = when {
            seats.isNotEmpty() -> seats.joinToString(", ")
            cnfRe.containsMatchIn(t) -> null
            racRe.containsMatchIn(t) -> "RAC"
            waitRe.containsMatchIn(t) -> "Waitlisted"
            else -> null
        }
        return EventInfo(EventKind.TRAIN, status, pnr, no, day?.value, pickMinute(t, day, status, true), route(t, 2), state, null)
    }

    private fun flights(t: String, msgDay: LocalDate, status: EventStatus): List<EventInfo>? {
        val pnr = flightPnrRe.findAll(t).map { it.groupValues[1] }.firstOrNull { it != "STATUS" && it != "NUMBER" }
        val nums = flightNoRe.findAll(t).map { At(it.range.first, it.range.last + 1, it.groupValues[1] + " " + it.groupValues[2]) }.toList()
        if (busWordRe.containsMatchIn(t) && nums.isEmpty()) return null
        if (!flightWordRe.containsMatchIn(t) && (nums.isEmpty() || pnr == null)) return null
        if (nums.isEmpty() && pnr == null) return null
        val all = dates(t, msgDay)
        val distinctNums = nums.distinctBy { it.value }
        val distinctDays = all.map { it.value }.distinct()

        fun one(text: String, n: String?, r: String?): EventInfo {
            val ds = dates(text, msgDay)
            val after = n?.let { num -> flightNoRe.findAll(text).firstOrNull { it.groupValues[1] + " " + it.groupValues[2] == num }?.range?.first } ?: text.length
            val day = pickDay(text, ds, status, after)
            return EventInfo(EventKind.FLIGHT, status, r, n, day?.value, pickMinute(text, day, status, true), route(text, 3), null, null)
        }
        if (status == EventStatus.BOOKED && distinctNums.size > 1 && distinctDays.size > 1) {
            // Several flights on several days: only when each flight clearly has its own date.
            if (distinctNums.size != distinctDays.size) return emptyList()
            val starts = if (all.first().start < distinctNums.first().start) all.distinctBy { it.value }.map { it.start } else distinctNums.map { it.start }
            val parts = starts.mapIndexed { i, s -> t.substring(s, starts.getOrElse(i + 1) { t.length }) }
            val legs = parts.mapNotNull { p -> flightNoRe.find(p)?.let { one(p, it.groupValues[1] + " " + it.groupValues[2], pnr) } }
            return if (legs.size == distinctNums.size && legs.all { it.day != null }) legs else emptyList()
        }
        return listOf(one(t, distinctNums.firstOrNull()?.value, pnr))
    }

    private fun bus(t: String, msgDay: LocalDate, status: EventStatus): EventInfo? {
        if (!busWordRe.containsMatchIn(t) || !journeyRe.containsMatchIn(t)) return null
        val ref = busRefRe.findAll(t).map { it.groupValues[1] }.firstOrNull { r -> r.any(Char::isDigit) } ?: return null
        val day = pickDay(t, dates(t, msgDay), status, t.length)
        return EventInfo(EventKind.BUS, status, ref, null, day?.value, pickMinute(t, day, status, true), route(t, 3), null, null)
    }

    private fun appointment(t: String, msgDay: LocalDate, status: EventStatus): EventInfo? {
        if (!apptWordRe.containsMatchIn(t) || !apptYesRe.containsMatchIn(t)) return null
        if (apptNoRe.containsMatchIn(t) && !apptDoneRe.containsMatchIn(t)) return null
        if (Regex("""\bmissed\b|\bfeedback\b""", I).containsMatchIn(t)) return null
        val day = pickDay(t, dates(t, msgDay), status, t.length)
        if (day == null && status == EventStatus.BOOKED) return null
        val place = doctorRe.find(t)?.groupValues?.get(1)?.trim() ?: atRe.find(t)?.groupValues?.get(1)?.trim()
        return EventInfo(EventKind.APPOINTMENT, status, null, null, day?.value, pickMinute(t, day, status, false), null, null, place?.take(40))
    }

    private fun route(t: String, minCode: Int): String? {
        val m = tagRouteRe.find(t)
            ?: codeRouteRe.findAll(t).firstOrNull { it.groupValues[1].length >= minCode && it.groupValues[2].length >= minCode && it.groupValues[1] != it.groupValues[2] }
            ?: cityRouteRe.findAll(t).firstOrNull { !notCityRe.containsMatchIn(it.groupValues[1]) && !notCityRe.containsMatchIn(it.groupValues[2]) }
            ?: return null
        return m.groupValues[1] + " → " + m.groupValues[2]
    }

    private fun before(t: String, pos: Int, n: Int) = t.substring((pos - n).coerceAtLeast(0), pos)

    /** Every date that can be read with certainty. A weekday that doesn't match its date rules that date out. */
    private fun dates(t: String, msgDay: LocalDate): List<At<Long>> {
        val out = ArrayList<At<Long>>()
        fun add(r: IntRange, y: Int?, m: Int, d: Int) {
            if (out.any { r.first < it.end && it.start <= r.last }) return
            val date = runCatching {
                if (y != null) LocalDate.of(if (y < 100) 2000 + y else y, m, d)
                else LocalDate.of(msgDay.year, m, d).let { if (it.isBefore(msgDay.minusDays(90))) it.plusYears(1) else it }
            }.getOrNull() ?: return
            weekdayBeforeRe.find(before(t, r.first, 14))?.let {
                if (!date.dayOfWeek.name.startsWith(it.groupValues[1].uppercase())) return
            }
            out += At(r.first, r.last + 1, date.toEpochDay())
        }
        fun month(s: String) = MONTHS.indexOf(s.lowercase().take(3)) / 3 + 1
        isoRe.findAll(t).forEach { add(it.range, it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }
        numRe.findAll(t).forEach { add(it.range, it.groupValues[4].toInt(), it.groupValues[3].toInt(), it.groupValues[1].toInt()) }
        dayMonRe.findAll(t).forEach {
            // "28 Dec 18" could be a time or a seat: use two digits as a year only when it's this year or next.
            val y = it.groupValues[3].toIntOrNull()?.takeIf { y -> y >= 100 || y == msgDay.year % 100 || y == (msgDay.year + 1) % 100 }
            add(it.range, y, month(it.groupValues[2]), it.groupValues[1].toInt())
        }
        monDayRe.findAll(t).forEach { add(it.range, it.groupValues[3].toIntOrNull(), month(it.groupValues[1]), it.groupValues[2].toInt()) }
        relRe.findAll(t).forEach {
            val day = if (it.value.equals("today", true)) msgDay else msgDay.plusDays(1)
            if (out.isEmpty()) out += At(it.range.first, it.range.last + 1, day.toEpochDay())
        }
        val first = msgDay.toEpochDay()
        return out.filter { it.value in first..first + 365 }.sortedBy { it.start }
    }

    /** The event's date, or null when several dates are possible. */
    private fun pickDay(t: String, dates: List<At<Long>>, status: EventStatus, anchor: Int): At<Long>? {
        if (status == EventStatus.CHANGED) dates.lastOrNull { newTimeRe.containsMatchIn(before(t, it.start, 60)) }?.let { return it }
        dates.firstOrNull { dojRe.containsMatchIn(before(t, it.start, 20)) }?.let { return it }
        if (dates.map { it.value }.distinct().size == 1) return dates.first()
        val after = dates.filter { it.start >= anchor }
        return if (after.map { it.value }.distinct().size == 1) after.first() else null
    }

    private fun times(t: String, strict: Boolean): List<At<Int>> = timeRe.findAll(t).mapNotNull { m ->
        val g = m.groupValues
        val v = when {
            g[3].isNotEmpty() -> clock12(g[1].toInt(), g[2].toInt(), g[3])
            g[5].isNotEmpty() -> clock12(g[4].toInt(), 0, g[5])
            g[6].isNotEmpty() -> {
                val h = g[6].toInt()
                // "5:30" for a clinic could be morning or evening. Trains and flights use the 24-hour clock.
                if (strict && h < 12 && g[6].length == 1 && g[8].isEmpty()) null else clock24(h, g[7].toInt())
            }
            else -> clock24(g[9].toInt(), g[10].toInt())
        }
        v?.let { At(m.range.first, m.range.last + 1, it) }
    }.toList()

    private fun clock12(h: Int, m: Int, ap: String): Int? =
        if (h !in 1..12 || m > 59) null else (h % 12 + if (ap.lowercase() == "p") 12 else 0) * 60 + m

    private fun clock24(h: Int, m: Int): Int? = if (h > 23 || m > 59) null else h * 60 + m

    private fun pickMinute(t: String, day: At<Long>?, status: EventStatus, travel: Boolean): Int? {
        val all = times(t, strict = !travel)
        if (all.isEmpty()) return null
        if (status == EventStatus.CHANGED) {
            all.lastOrNull { newTimeRe.containsMatchIn(before(t, it.start, 60)) }?.let { return it.value }
            return all.map { it.value }.distinct().singleOrNull()
        }
        if (travel) all.firstOrNull { departRe.containsMatchIn(before(t, it.start, 24)) }?.let { return it.value }
        val ok = all.filter { !notStartRe.containsMatchIn(before(t, it.start, 26)) }
        ok.map { it.value }.distinct().singleOrNull()?.let { return it }
        // "28 Dec 06:15-09:05": the first time right after the date is the start.
        return day?.let { d -> ok.firstOrNull { it.start >= d.end && it.start - d.end <= 12 }?.value }
    }
}

/** One SMS about an event, as stored. */
data class EventMsg(val messageId: Long, val threadKey: String, val address: String, val date: Long, val info: EventInfo)

/** Your own changes to an entry. */
data class EventUser(val hidden: Boolean = false, val day: Long? = null, val minute: Int? = null, val editedAt: Long = 0)

/** A trip or appointment, put together from every SMS about it. */
data class UpcomingEvent(
    /** Stays the same when more SMS arrive about the same event. */
    val key: String,
    val kind: EventKind,
    val threadKey: String,
    val address: String,
    /** When the first SMS about it arrived. */
    val firstSeen: Long,
    /** When the date or time was last set. */
    val updated: Long,
    val ref: String?,
    val number: String?,
    val day: Long,
    val minute: Int?,
    val route: String?,
    val seats: String?,
    val place: String?,
    val cancelled: Boolean = false,
    /** A later SMS mentioned a change that couldn't be read for certain. */
    val check: Boolean = false,
    val edited: Boolean = false,
) {
    fun start(): LocalDateTime = LocalDate.ofEpochDay(day).atStartOfDay().plusMinutes((minute ?: 0).toLong())

    val title: String
        get() = when (kind) {
            EventKind.APPOINTMENT -> if (place?.startsWith("Dr") == true) "Appointment with $place" else place?.let { "Appointment at $it" } ?: "Appointment"
            else -> listOfNotNull(kind.label, number).joinToString(" ") + (route?.let { " · $it" } ?: "")
        }
}

object EventMath {
    /** Combines messages (any order) into events: later SMS update, reschedule or cancel earlier ones. */
    fun resolve(messages: List<EventMsg>, user: Map<String, EventUser> = emptyMap()): List<UpcomingEvent> {
        val out = ArrayList<UpcomingEvent>()
        for (m in messages.sortedWith(compareBy({ it.date }, { it.messageId }))) apply(out, m)
        return out.mapNotNull { e ->
            val u = user[e.key] ?: return@mapNotNull e
            when {
                u.hidden -> null
                u.day != null && u.editedAt >= e.updated -> e.copy(day = u.day, minute = u.minute, edited = true, check = false)
                else -> e
            }
        }
    }

    private fun apply(out: ArrayList<UpcomingEvent>, m: EventMsg) {
        val i = m.info
        val msgDay = m.date / 86_400_000L - 1
        val sameKind = out.withIndex().filter { it.value.kind == i.kind }
        var targets = when {
            i.ref != null -> sameKind.filter { it.value.ref == i.ref }
            i.kind == EventKind.APPOINTMENT -> sameKind.filter { it.value.threadKey == m.threadKey && !it.value.cancelled && it.value.day >= msgDay }
            i.number != null -> sameKind.filter { it.value.number == i.number && !it.value.cancelled && it.value.day >= msgDay }
            else -> emptyList()
        }
        if (i.ref != null && i.number != null) {
            val exact = targets.filter { it.value.number == null || it.value.number == i.number }
            // A rebooked passenger can get a new flight number on the same PNR.
            targets = if (exact.isEmpty() && i.status != EventStatus.BOOKED && targets.size == 1) targets else exact
        }

        when (i.status) {
            EventStatus.CANCELLED -> {
                if (i.ref == null) {
                    if (i.day != null) targets = targets.filter { it.value.day == i.day }
                    if (i.minute != null && targets.size > 1) targets = targets.filter { it.value.minute == i.minute }
                }
                val sure = i.ref != null || targets.size == 1
                targets.forEach { (n, e) -> out[n] = if (sure) e.copy(cancelled = true) else e.copy(check = true) }
            }
            EventStatus.CHANGED -> {
                val t = targets.singleOrNull()
                if (t == null) {
                    targets.forEach { (n, e) -> out[n] = e.copy(check = true) }
                    if (targets.isEmpty() && i.day != null && (i.ref != null || i.kind == EventKind.APPOINTMENT)) out += create(m, out).copy(check = i.minute == null)
                    return
                }
                val e = t.value
                val nothingNew = i.day == null && i.minute == null
                // 23:30 "now departs 01:15" is probably the next day, but the SMS doesn't say so.
                val pastMidnight = i.day == null && i.minute != null && e.minute != null && i.minute < e.minute - 360
                out[t.index] = if (nothingNew || pastMidnight) e.copy(check = true) else e.copy(
                    day = i.day ?: e.day,
                    minute = i.minute ?: if (i.day != null && i.day != e.day) null else e.minute,
                    number = i.number ?: e.number, updated = m.date,
                    check = i.minute == null && e.minute != null,
                )
            }
            EventStatus.BOOKED -> {
                val same = targets.firstOrNull {
                    val e = it.value
                    when {
                        i.day == null -> targets.size == 1
                        i.kind == EventKind.APPOINTMENT -> e.day == i.day && (e.minute == null || i.minute == null || e.minute == i.minute)
                        e.number != null && i.number != null -> true
                        i.kind == EventKind.FLIGHT -> e.day == i.day // one PNR can cover the way out and the way back
                        else -> true
                    }
                }
                if (same != null) {
                    val e = same.value
                    val moved = i.day != null && i.day != e.day
                    val newTime = i.minute != null && i.minute != e.minute
                    out[same.index] = e.copy(
                        day = i.day ?: e.day, minute = i.minute ?: if (moved) null else e.minute,
                        number = e.number ?: i.number, route = e.route ?: i.route, seats = i.seats ?: e.seats, place = e.place ?: i.place,
                        updated = if (moved || newTime) m.date else e.updated,
                        check = e.check && !(i.day != null && i.minute != null),
                    )
                } else if (i.day != null) out += create(m, out)
            }
        }
    }

    private fun create(m: EventMsg, others: List<UpcomingEvent>): UpcomingEvent {
        val i = m.info
        val base = if (i.ref != null) "${i.kind.code}:${i.ref}:${if (i.kind == EventKind.FLIGHT) i.number ?: i.day else ""}" else "${i.kind.code}:m${m.messageId}"
        // Two flights in one SMS, or two trains on one PNR, are separate entries: a repeated key would crash the list.
        val key = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base#$it" }.first { k -> others.none { it.key == k } }
        return UpcomingEvent(key, i.kind, m.threadKey, m.address, m.date, m.date, i.ref, i.number, i.day!!, i.minute, i.route, i.seats, i.place)
    }

    /** Still ahead, or started less than 3 hours ago. Entries without a time stay until the end of their day. */
    fun isUpcoming(e: UpcomingEvent, now: LocalDateTime): Boolean =
        if (e.minute == null) e.day >= now.toLocalDate().toEpochDay() else e.start().plusHours(3).isAfter(now)

    data class Reminder(val stage: Int, val at: LocalDateTime)

    /** 7 pm the evening before, then 3 hours before (never between 10 pm and 6 am), or 8 am on the day if the time isn't known. */
    fun reminders(e: UpcomingEvent): List<Reminder> {
        if (e.cancelled) return emptyList()
        val date = LocalDate.ofEpochDay(e.day)
        val evening = Reminder(1, date.minusDays(1).atTime(19, 0))
        val onDay = if (e.minute == null) date.atTime(8, 0) else e.start().minusHours(3)
        val awake = onDay.hour in 6..21
        return if (awake) listOf(evening, Reminder(2, onDay)) else listOf(evening)
    }

    /** The reminder to show now, if any. Ones that were already past when the SMS arrived are skipped: you've just read it. */
    fun dueStage(e: UpcomingEvent, remindedStage: Int, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): Int {
        val end = if (e.minute == null) LocalDate.ofEpochDay(e.day).atTime(20, 0) else e.start()
        if (!now.isBefore(end)) return 0
        val seen = Instant.ofEpochMilli(e.updated).atZone(zone).toLocalDateTime()
        return reminders(e).filter { it.stage > remindedStage && !it.at.isAfter(now) && it.at.isAfter(seen) }.maxOfOrNull { it.stage } ?: 0
    }

    fun nextReminder(events: List<UpcomingEvent>, now: LocalDateTime): LocalDateTime? =
        events.flatMap { reminders(it) }.map { it.at }.filter { it.isAfter(now) }.minOrNull()

    fun timeText(minute: Int): String {
        val h = minute / 60
        return "${if (h % 12 == 0) 12 else h % 12}:${(minute % 60).toString().padStart(2, '0')} ${if (h < 12) "am" else "pm"}"
    }

    fun dayText(day: Long, today: Long): String = when (day - today) {
        0L -> "Today"
        1L -> "Tomorrow"
        else -> LocalDate.ofEpochDay(day).let {
            fun cap(s: String) = s.take(3).lowercase().replaceFirstChar(Char::uppercase)
            "${cap(it.dayOfWeek.name)}, ${it.dayOfMonth} ${cap(it.month.name)}" + if (it.year != LocalDate.ofEpochDay(today).year) " ${it.year}" else ""
        }
    }

    fun whenText(e: UpcomingEvent, today: Long): String = dayText(e.day, today) + (e.minute?.let { ", " + timeText(it) } ?: "")
}
