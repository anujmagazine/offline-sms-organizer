package org.newsms.organizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.newsms.organizer.core.EventInfo
import org.newsms.organizer.core.EventKind
import org.newsms.organizer.core.EventMath
import org.newsms.organizer.core.EventMsg
import org.newsms.organizer.core.EventParser
import org.newsms.organizer.core.EventStatus
import org.newsms.organizer.core.EventUser
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** All messages, names and numbers here are made up. */
class EventParserTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(d: Int, h: Int = 10, mi: Int = 0, m: Int = 12, y: Int = 2026) =
        LocalDateTime.of(y, m, d, h, mi).atZone(zone).toInstant().toEpochMilli()
    private fun day(d: Int, m: Int = 12, y: Int = 2026) = LocalDate.of(y, m, d).toEpochDay()
    private fun all(body: String, from: String = "VM-DEMOCO-S", date: Long = at(20)) = EventParser.parse(from, body, date, zone)
    private fun one(body: String, from: String = "VM-DEMOCO-S", date: Long = at(20)): EventInfo = all(body, from, date).single()
    private fun check(e: EventInfo, kind: EventKind, d: Long?, min: Int?) {
        assertEquals(kind, e.kind); assertEquals(d, e.day); assertEquals(min, e.minute)
    }

    @Test fun trainTickets() {
        val a = one("PNR:2400000001,TRN:12951,DOJ:28-12-26,3A,MMCT-NDLS,DP:17:00,Boarding at MMCT only,DEMO USER+1,B4 23,B4 24,Fare:5460,C Fee:17.7+PG Charges")
        check(a, EventKind.TRAIN, day(28), 17 * 60)
        assertEquals("2400000001", a.ref); assertEquals("12951", a.number)
        assertEquals("MMCT → NDLS", a.route); assertEquals("B4 23, B4 24", a.seats)
        val b = one("PNR: 2400000002, TRN: 16723, DOJ: 05-01-2027, CLS: SL, FR: MS, TO: QLN, DPRT: 20:55, BKNG STS: WL 12")
        check(b, EventKind.TRAIN, day(5, 1, 2027), 20 * 60 + 55)
        assertEquals("Waitlisted", b.seats); assertEquals("MS → QLN", b.route)
        val c = one("Chart prepared. PNR 2400000001 Train 12951 Dt 28-12-26 MMCT-NDLS Dep 17:00 P1 B4,23 P2 B4,24")
        check(c, EventKind.TRAIN, day(28), 17 * 60); assertEquals("B4 23, B4 24", c.seats)
        check(one("PNR:2400000003,TRN:12951,DOJ:28-12-26,3A,MMCT-NDLS,DP:N.A.,B4 23"), EventKind.TRAIN, day(28), null)
    }

    @Test fun flights() {
        val a = one("Your booking is confirmed. PNR: ABC123, Flight 6E 2134, BLR-DEL, 28 Dec 26, 06:15-09:05. Web check-in opens 48 hrs before.")
        check(a, EventKind.FLIGHT, day(28), 375)
        assertEquals("6E 2134", a.number); assertEquals("ABC123", a.ref); assertEquals("BLR → DEL", a.route)
        check(one("Dear Guest, flight AI-505 DEL-BOM on 28Dec26 dep 1830 hrs, arr 2040 hrs. PNR XYZ789"), EventKind.FLIGHT, day(28), 1110)
        check(one("Web check-in is open for flight QP 1102 Bengaluru to Mumbai on Mon, 28 Dec 2026. Departure: 7:40 PM. Report by 5:40 PM. PNR: QWE45R"), EventKind.FLIGHT, day(28), 1180)
        assertNull(one("Booked on 20 Dec, travel 28 Dec or 29 Dec. Flight PNR ABC123").day)
    }

    @Test fun returnFlightsBecomeTwoEntries() {
        val l = all("IndiGo PNR ABC123: 6E 2134 BLR-DEL 28 Dec 06:15; 6E 2135 DEL-BLR 02 Jan 21:30")
        assertEquals(listOf(day(28), day(2, 1, 2027)), l.map { it.day })
        assertEquals(listOf(375, 1290), l.map { it.minute })
        val m = all("IndiGo PNR ABC123: 28 Dec 6E 2134 BLR-DEL 06:15; 02 Jan 6E 2135 DEL-BLR 21:30")
        assertEquals(listOf("6E 2134", "6E 2135"), m.map { it.number })
        assertEquals(listOf(day(28), day(2, 1, 2027)), m.map { it.day })
        assertTrue(all("IndiGo PNR ABC123: 6E 2134, 6E 77, 6E 2135 on 28 Dec and 2 Jan").isEmpty())
    }

    @Test fun buses() {
        val b = one("Your bus ticket is booked. Ticket No: TN12345678, Pune to Goa, DOJ: 28-12-2026, Departure: 09:30 PM")
        check(b, EventKind.BUS, day(28), 21 * 60 + 30); assertEquals("Pune → Goa", b.route)
    }

    @Test fun appointments() {
        val a = one("Dear Demo, your appointment with Dr. Asha Demo at Demo Clinic is confirmed for 28 Dec 2026 at 10:30 AM. To reschedule call us.")
        check(a, EventKind.APPOINTMENT, day(28), 630); assertEquals("Dr. Asha Demo", a.place); assertEquals(EventStatus.BOOKED, a.status)
        check(one("Reminder: you have an appointment tomorrow at 5 pm at Demo Dental."), EventKind.APPOINTMENT, day(21), 1020)
        check(one("Your passport appointment is scheduled on 28/12/2026 at 10:15 hrs. Carry originals."), EventKind.APPOINTMENT, day(28), 615)
        check(one("Your appointment is confirmed on 28-12-2026 at 5:30. Demo Clinic"), EventKind.APPOINTMENT, day(28), null) // am or pm?
    }

    @Test fun skipsWhatIsNotAnEvent() {
        listOf(
            "Book your appointment before 28 Dec and get 20% off on a full body checkup",
            "Book an appointment online by 28 Dec 2026. Slots available",
            "You missed your appointment on 28 Dec. Please call us.",
            "Fly from Rs 1999! Book flights by 28 Dec for travel till 31 Mar. T&C apply",
            "Train no 12951 will run with extra coaches from 28 Dec",
            "Your bus pass expires on 28 Dec",
            "Rs 5460 debited from a/c XX1234 on 28-12-26 to IRCTC",
            "482913 is the OTP for your flight booking PNR ABC123 on 28 Dec",
            "Your appointment is confirmed for Tue, 28 Dec 2026 at 10 AM", // it's a Monday
            "Thank you for visiting Demo Clinic on 20 Dec. Share feedback about your appointment",
        ).forEach { assertTrue(it, all(it).isEmpty()) }
        assertTrue(all("Your appointment is confirmed for 28 Dec 2026 at 10 AM", from = "+919000000001").isEmpty())
        assertTrue(all("Your appointment was confirmed for 18 Dec 2026 at 10 AM").isEmpty())
    }

    @Test fun cancellationWording() {
        fun st(s: String) = all(s).firstOrNull()?.status
        assertEquals(EventStatus.CANCELLED, st("Your ticket with PNR 2400000001 for train 12951 has been cancelled. Refund in 5 days"))
        assertEquals(EventStatus.CANCELLED, st("Flight 6E 2134 on 28 Dec stands cancelled. PNR ABC123"))
        assertEquals(EventStatus.BOOKED, st("PNR 2400000001 train 12951 DOJ 28-12-26. If train is cancelled, refund is automatic"))
        assertEquals(EventStatus.CHANGED, st("PNR 2400000001 train 12951 DOJ 28-12-26 has been partially cancelled"))
    }

    // ---------- Putting messages together ----------

    private var nextId = 1L
    private fun msg(body: String, date: Long, from: String = "VM-DEMOCO-S") =
        all(body, from, date).map { EventMsg(nextId++, "DEMOCO", from, date, it) }
    private val ticket = "PNR:2400000001,TRN:12951,DOJ:28-12-26,3A,MMCT-NDLS,DP:17:00,B4 23"

    @Test fun repeatsMergeAndChangesUpdate() {
        val base = msg(ticket, at(20)) + msg("Chart prepared. PNR 2400000001 Train 12951 Dt 28-12-26 Dep 17:00 B2,11", at(28, 13))
        val e = EventMath.resolve(base).single()
        assertEquals("B2 11", e.seats); assertEquals(at(20), e.updated)
        val late = EventMath.resolve(base + msg("Train 12951 PNR 2400000001 is rescheduled to depart at 19:40", at(28, 14))).single()
        assertEquals(1180, late.minute); assertEquals(day(28), late.day); assertFalse(late.check)
        val vague = EventMath.resolve(base + msg("Train 12951 PNR 2400000001 is running late. Check status", at(28, 14))).single()
        assertTrue(vague.check); assertEquals(1020, vague.minute)
    }

    @Test fun cancelsTheRightOne() {
        val two = msg(ticket, at(20)) + msg(ticket.replace("0001", "0002").replace("28-12", "30-12"), at(20))
        val r = EventMath.resolve(two + msg("PNR 2400000001 train 12951 has been cancelled", at(21)))
        assertEquals(listOf(true, false), r.sortedBy { it.day }.map { it.cancelled })
        val appts = msg("Your appointment is confirmed for 28 Dec 2026 at 10 AM", at(20)) + msg("Your appointment is confirmed for 29 Dec 2026 at 10 AM", at(20, 11))
        assertEquals(1, EventMath.resolve(appts + msg("Your appointment on 29 Dec has been cancelled", at(21))).count { it.cancelled })
        val unsure = EventMath.resolve(appts + msg("Your appointment has been cancelled", at(21)))
        assertTrue(unsure.none { it.cancelled } && unsure.all { it.check })
    }

    @Test fun appointmentMoves() {
        val a = msg("Your appointment with Dr Demo is confirmed for 28 Dec 2026 at 10 AM", at(20))
        val e = EventMath.resolve(a + msg("Your appointment with Dr Demo on 28 Dec has been rescheduled to 30 Dec 2026 at 4:30 PM", at(21))).single()
        assertEquals(day(30), e.day); assertEquals(990, e.minute)
    }

    @Test fun flightDelayedPastMidnightIsNotGuessed() {
        val f = msg("PNR ABC123 flight 6E 2134 BLR-DEL 28 Dec 23:30", at(20))
        val e = EventMath.resolve(f + msg("PNR ABC123 flight 6E 2134 is delayed. New departure time 01:15", at(28, 20))).single()
        assertTrue(e.check); assertEquals(1410, e.minute)
    }

    @Test fun yourChangesWinUntilANewerSms() {
        val a = msg(ticket, at(20))
        val key = EventMath.resolve(a).single().key
        val mine = mapOf(key to EventUser(day = day(29), minute = 600, editedAt = at(21)))
        assertEquals(day(29), EventMath.resolve(a, mine).single().day)
        val newer = a + msg("Train 12951 PNR 2400000001 is rescheduled to depart at 19:40", at(28, 14))
        assertEquals(1180, EventMath.resolve(newer, mine).single().minute)
        assertTrue(EventMath.resolve(newer, mapOf(key to EventUser(hidden = true))).isEmpty())
    }

    @Test fun reminderTimes() {
        val e = EventMath.resolve(msg(ticket, at(20))).single()
        fun stage(d: Int, h: Int, done: Int = 0) = EventMath.dueStage(e, done, LocalDateTime.of(2026, 12, d, h, 0), zone)
        assertEquals(0, stage(27, 18)); assertEquals(1, stage(27, 19)); assertEquals(0, stage(27, 20, done = 1))
        assertEquals(2, stage(28, 14, done = 1)); assertEquals(0, stage(28, 17))
        assertEquals(LocalDateTime.of(2026, 12, 27, 19, 0), EventMath.nextReminder(listOf(e), LocalDateTime.of(2026, 12, 21, 0, 0)))
        // Booked an hour before leaving: no reminder about what you just booked.
        val late = EventMath.resolve(msg(ticket, at(28, 16))).single()
        assertEquals(0, EventMath.dueStage(late, 0, LocalDateTime.of(2026, 12, 28, 16, 5), zone))
        // A 6 am flight: only the evening before, not at 3 am.
        assertEquals(1, EventMath.reminders(e.copy(minute = 360)).size)
        assertTrue(EventMath.reminders(e.copy(cancelled = true)).isEmpty())
        assertTrue(EventMath.isUpcoming(e, LocalDateTime.of(2026, 12, 28, 19, 0)))
        assertFalse(EventMath.isUpcoming(e, LocalDateTime.of(2026, 12, 28, 21, 0)))
    }

    @Test fun longOddMessagesStayFast() {
        val t0 = System.nanoTime()
        listOf("appointment confirmed ", "28 Dec ", "PNR ABC123 6E 2134 ", "AB-", "10:30 ", "new new ", "cancelled ", "Aaa Bbb ", "delayed to ").forEach { all(it.repeat(1200 / it.length)) }
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 3000)
    }
}
