package org.newsms.organizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.newsms.organizer.core.MoneyBill
import org.newsms.organizer.core.MoneyInfo
import org.newsms.organizer.core.MoneyKind
import org.newsms.organizer.core.MoneyMath
import org.newsms.organizer.core.MoneyParser
import org.newsms.organizer.core.MoneyTxn
import java.time.LocalDate
import java.time.ZoneOffset

class MoneyParserTest {
    private val zone = ZoneOffset.UTC
    /** 10 Dec 2026, 10:00 UTC. */
    private val msgDate = LocalDate.of(2026, 12, 10).atTime(10, 0).toInstant(zone).toEpochMilli()
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()
    private fun p(body: String, address: String = "VM-HDFCBK"): MoneyInfo? = MoneyParser.parse(address, body, msgDate, zone)

    // ---------- Spending ----------

    @Test fun upiDebitWithBalance() {
        val r = p("Rs.500.00 debited from A/c XX1234 on 10-12-26 to VPA swiggy@icici (UPI Ref No 600000000001). Avl Bal Rs 10,250.75")!!
        assertEquals(MoneyKind.DEBIT, r.kind)
        assertEquals(50_000L, r.amountPaise) // not the balance
        assertEquals("1234", r.account)
        assertEquals("swiggy@icici", r.merchant)
    }

    @Test fun cardSpendAtMerchant() {
        val r = p("You've spent INR 2,349.00 on your HDFC Bank Credit Card ending 4321 at AMAZON PAY INDIA on 2026-12-10:14:02:11. Avl limit: INR 47,651.00")!!
        assertEquals(MoneyKind.DEBIT, r.kind)
        assertEquals(234_900L, r.amountPaise)
        assertEquals("4321", r.account)
        assertEquals("card", r.channel)
        assertEquals("AMAZON PAY INDIA", r.merchant)
    }

    @Test fun sbiStyleDebit() {
        val r = p("Dear UPI user A/C X9876 debited by 150.0 on date 10Dec26 trf to RAMESH KUMAR Refno 600000000002. If not u? call 1800000001. -SBI", "AD-SBIUPI")!!
        assertEquals(MoneyKind.DEBIT, r.kind)
        assertEquals("9876", r.account)
    }

    @Test fun atmWithdrawal() {
        val r = p("Rs 3000 withdrawn from your a/c XXXXXX5678 at ATM KORAMANGALA on 10-Dec-26. Avl bal Rs 12,000", "JD-ICICIB")!!
        assertEquals(MoneyKind.DEBIT, r.kind)
        assertEquals(300_000L, r.amountPaise)
        assertEquals("5678", r.account)
    }

    // ---------- Money received ----------

    @Test fun salaryCredit() {
        val r = p("Your A/c XX1234 is credited with INR 85,000.00 on 01-12-2026 by NEFT from ACME TECHNOLOGIES PVT LTD. Avl Bal INR 95,250.75")!!
        assertEquals(MoneyKind.CREDIT, r.kind)
        assertEquals(8_500_000L, r.amountPaise)
        assertEquals("ACME TECHNOLOGIES PVT LTD", r.merchant)
    }

    @Test fun refundCredit() {
        val r = p("Refund of Rs 499.00 credited to your card ending 4321 from FLIPKART on 09-12-26.")!!
        assertEquals(MoneyKind.CREDIT, r.kind)
        assertEquals(49_900L, r.amountPaise)
    }

    // ---------- Not transactions ----------

    @Test fun ignoresOtpPromosRequestsAndFailures() {
        assertNull(p("482913 is your OTP for a transaction of Rs 2000 at AMAZON on card XX4321. Do not share it with anyone."))
        assertNull(p("Get a pre-approved loan of up to Rs 5,00,000! Apply now", "VM-HDFCBK"))
        assertNull(p("RAMESH has requested Rs 500 from you on Google Pay. Approve only if you know them", "AD-GPAY"))
        assertNull(p("Txn of Rs 1200 on card XX4321 at MYNTRA failed due to insufficient balance."))
        assertNull(p("Rs 500 will be debited from your a/c XX1234 on 15-12-26 for SIP"))
        assertNull(p("Hi, I sent you Rs 500 for dinner", "+919000000001")) // a person, not a bank
    }

    @Test fun creditCardBillPaymentIsATransferNotSpending() {
        val r = p("Rs 12,500.00 debited from A/c XX1234 towards your ICICI credit card XX4321 payment on 10-12-26.")!!
        assertEquals(MoneyKind.TRANSFER, r.kind)
    }

    // ---------- Bills ----------

    @Test fun creditCardStatement() {
        val r = p("HDFC Bank Credit Card XX4321 statement: Total Amt Due Rs 12,345.67, Min Amt Due Rs 620.00. Payment Due Date 28-Dec-26. Ignore if already paid.")!!
        assertEquals(MoneyKind.BILL, r.kind)
        assertEquals(1_234_567L, r.amountPaise) // total, not minimum
        assertEquals(day(2026, 12, 28), r.dueEpochDay)
        assertEquals("Credit card", r.billType)
        assertEquals("4321", r.account)
    }

    @Test fun electricityBillWithoutYear() {
        val r = p("Dear Consumer, your BESCOM electricity bill of Rs 1,234 for A/c 9000000015 is due on 15th Jan. Pay online to avoid late fee.", "VM-BESCOM")!!
        assertEquals(MoneyKind.BILL, r.kind)
        assertEquals(123_400L, r.amountPaise)
        assertEquals(day(2027, 1, 15), r.dueEpochDay) // next January, not last
        assertEquals("Electricity", r.billType)
    }

    @Test fun mobileBillPayBy() {
        val r = p("Your Airtel postpaid bill of Rs.799 for 98xxxxxx10 is generated. Pay by 20/12/2026 to enjoy uninterrupted services.", "VK-AIRTEL")!!
        assertEquals(MoneyKind.BILL, r.kind)
        assertEquals(79_900L, r.amountPaise)
        assertEquals(day(2026, 12, 20), r.dueEpochDay)
        assertEquals("Mobile", r.billType)
    }

    @Test fun paymentReceivedByBiller() {
        val r = p("Thank you for your payment of Rs 1,234 towards BESCOM account 9000000015.", "VM-BESCOM")!!
        assertEquals(MoneyKind.PAYMENT_RECEIVED, r.kind)
        assertEquals(123_400L, r.amountPaise)
    }

    @Test fun billWithoutDueDateIsSkipped() {
        assertNull(p("Your bill is due. Please pay soon.", "VM-BESCOM"))
    }

    // ---------- Totals and bills logic ----------

    private fun txn(id: Long, min: Int, kind: MoneyKind, rupees: Long, account: String? = "1234", merchant: String? = null) =
        MoneyTxn(id, "HDFCBK", "VM-HDFCBK", msgDate + min * 60_000L, kind, rupees * 100, account, "account", merchant)

    @Test fun duplicateSmsForOnePaymentCountOnce() {
        val s = MoneyMath.summarize(
            listOf(
                txn(1, 0, MoneyKind.DEBIT, 500, merchant = "SWIGGY"),
                txn(2, 2, MoneyKind.DEBIT, 500, account = null), // second SMS for the same payment
                txn(3, 60, MoneyKind.DEBIT, 500, merchant = "SWIGGY"), // a real second order an hour later
                txn(4, 90, MoneyKind.CREDIT, 2000),
            )
        )
        assertEquals(100_000L, s.spentPaise)
        assertEquals(200_000L, s.receivedPaise)
        assertEquals(3, s.txns.size)
        assertEquals("SWIGGY" to 100_000L, s.topPlaces.first())
    }

    @Test fun openBillsKeepLatestAndDropPaid() {
        val today = day(2026, 12, 10)
        fun bill(id: Long, thread: String, msgDay: Int, due: Long) =
            MoneyBill(id, thread, thread, msgDate + msgDay * 86_400_000L, 100_00, "Bill", due, null)
        val bills = listOf(
            bill(1, "BESCOM", -30, day(2026, 11, 15)), // older bill from the same sender: replaced by the newer one
            bill(2, "BESCOM", 0, day(2026, 12, 20)),
            bill(3, "AIRTEL", 0, day(2026, 12, 12)),
            bill(4, "HDFCBK", -1, day(2026, 12, 14)), // paid: biller confirmed afterwards
            bill(5, "JIO", -40, day(2026, 11, 1)),     // more than a week overdue: hidden
            bill(6, "TATAPLAY", 0, day(2026, 12, 18)),  // marked paid by the user
        )
        val open = MoneyMath.openBills(bills, acks = listOf("HDFCBK" to msgDate), paidIds = setOf(6L), todayEpochDay = today)
        assertEquals(listOf(3L, 2L), open.map { it.messageId })
    }

    /**
     * Android's regex engine (ICU) reads "[:" as the start of a [:name:] class, which desktop Java does not,
     * so such a pattern passes these tests but fails on the phone. Colons in brackets must be escaped.
     */
    @Test fun regexesAreSafeForAndroid() {
        val bad = java.io.File("src/main/java/org/newsms/organizer").walk().filter { it.extension == "kt" }
            .flatMap { f -> f.readLines().mapIndexedNotNull { i, line -> if (Regex("""(?<!\\)\[:""").containsMatchIn(line)) "${f.name}:${i + 1}" else null } }
            .toList()
        assertEquals(emptyList<String>(), bad)
    }

    @Test fun formatsRupeesIndianStyle() {
        assertEquals("₹1,23,456", MoneyMath.format(12_345_600))
        assertEquals("₹1,234.50", MoneyMath.format(123_450))
        assertEquals("due tomorrow", MoneyMath.dueText(day(2026, 12, 11), day(2026, 12, 10)))
    }
}
