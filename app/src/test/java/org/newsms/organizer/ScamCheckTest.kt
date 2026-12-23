package org.newsms.organizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.newsms.organizer.core.Category
import org.newsms.organizer.core.Classifier
import org.newsms.organizer.core.ScamCheck
import org.newsms.organizer.core.ScamCheck.Level

/** Synthetic examples modelled on common Indian SMS scams and genuine messages (no real data). */
class ScamCheckTest {

    private fun level(address: String, body: String) = ScamCheck.check(address, body)?.level

    // ---------- Scams that must be flagged ----------

    @Test fun kycBlockFromMobileWithLink() = assertEquals(
        Level.DANGER,
        level("+919000000002", "Dear Customer, your SBI account will be blocked today. Update KYC now: http://sbi-kyc-update.xyz/login")
    )

    @Test fun electricityDisconnectionCallScam() = assertEquals(
        Level.DANGER,
        level("9000000005", "Dear Consumer, your electricity power will be disconnected tonight at 9.30 pm because your previous month bill was not updated. Please immediately contact our officer 9000000006")
    )

    @Test fun apkLink() = assertEquals(
        Level.DANGER,
        level("VM-RTOGOV", "Your traffic e-challan of Rs 500 is pending. Download the app to pay: http://echallan-pay.in/rto.apk")
    )

    @Test fun otpByMistake() = assertEquals(
        Level.DANGER,
        level("9000000004", "Hi, I sent an OTP to your number by mistake. Please share the OTP with me, urgent.")
    )

    @Test fun pinToReceiveMoney() = assertEquals(
        Level.DANGER,
        level("9000000013", "Congratulations! Rs 5,000 cashback is waiting. Enter your UPI PIN to receive the money in your account.")
    )

    @Test fun lookalikeBankSite() {
        val r = ScamCheck.check("9000000014", "HDFC Bank: your netbanking is suspended. Verify at hdfc-netbanking-verify.com")
        assertEquals(Level.DANGER, r?.level)
        assertTrue(r!!.reasons.any { it.contains("well-known company") })
    }

    @Test fun indiaPostParcelShortLink() = assertEquals(
        Level.DANGER,
        level("+12025550101", "India Post: your parcel is held due to incomplete address. Update within 24 hours: bit.ly/3xYzAbc")
    )

    @Test fun rewardPointsFromMobileIsCaution() = assertEquals(
        Level.CAUTION,
        level("9000000011", "Your credit card reward points worth Rs 4,999 expire today. Redeem now by calling 9000000010")
    )

    @Test fun partTimeJob() = assertEquals(
        Level.CAUTION,
        level("9000000012", "Part time job! Earn Rs 5000 daily from home. Contact on t.me/easyjobs123")
    )

    @Test fun clearScamsGoToSpam() = assertEquals(
        Category.SPAM,
        Classifier.classify("+919000000002", "Dear Customer, your SBI account will be blocked today. Update KYC now: http://sbi-kyc-update.xyz/login", true, null).category
    )

    // ---------- Genuine messages that must not be flagged ----------

    @Test fun genuineDebitAlert() = assertNull(
        level("VM-HDFCBK-S", "Rs 500.00 debited from A/c XX1234 on 08-12-26 to VPA shop@okaxis. UPI Ref 600000000003. Not you? Call 18000000002 to block your card.")
    )

    @Test fun genuineOtpWithWarning() = assertNull(
        level("AX-ICICIB-T", "482913 is the OTP for your transaction of Rs 2,000. Do not share this OTP with anyone, including bank staff.")
    )

    @Test fun advisedNotToShare() = assertNull(
        level("JD-SBIINB-S", "OTP for login is 118274. You are advised not to share the OTP with anyone. -SBI")
    )

    @Test fun genuineBillWithOfficialLink() = assertNull(
        level("BP-AIRTEL-S", "Your Airtel bill of Rs 599 is due on 15-Dec. Pay at https://www.airtel.in/pay to avoid late fee.")
    )

    @Test fun registeredPromoWithShortLinkIsNotFlagged() = assertNull(
        level("AD-MYNTRA-P", "Flat 60% off on top brands! Biggest sale of the year. Shop now: https://bit.ly/myn60 T&C")
    )

    @Test fun friendSharingLink() = assertNull(
        level("+919000000003", "Look at this video www.youtube.com/watch?v=abc123 so funny")
    )

    @Test fun friendMentionsUpi() = assertNull(
        level("9000000003", "I paid you back via UPI just now, check your account")
    )

    @Test fun friendMentionsParcel() = assertNull(
        level("9000000003", "Got your parcel today, thank you!")
    )

    @Test fun amazonOfficialShortLink() = assertNull(
        level("VM-AMAZON-S", "Your order has been delivered. Rate it at https://amzn.in/d/abc123")
    )

    // ---------- Links and senders ----------

    @Test fun findsBareAndFullLinks() {
        val links = ScamCheck.links("Visit sbi-kyc.top/a, or http://192.168.1.5/x. Mail me at a@gmail.com")
        assertEquals(listOf("sbi-kyc.top/a", "http://192.168.1.5/x"), links.map { it.text })
        assertEquals("sbi-kyc.top", links[0].host)
        assertTrue(links.all { it.risky })
    }

    @Test fun vpaIsNotALink() = assertEquals(0, ScamCheck.links("Paid to ramesh@oksbi via UPI").size)

    @Test fun senderLabels() {
        assertEquals("Registered sender · Transactional", ScamCheck.senderLabel("AX-HDFCBK-T"))
        assertEquals("Registered sender", ScamCheck.senderLabel("VM-HDFCBK"))
        assertEquals("Number from outside India", ScamCheck.senderLabel("+12025550101"))
        assertNull(ScamCheck.senderLabel("+919000000003"))
    }

    @Test fun deliveryLinkFromStranger() = assertEquals(
        Level.DANGER, level("9000000009", "Your parcel delivery failed. Reschedule here: https://track-parcel-now.com/r")
    )

    @Test fun foreignLotteryWithShortLinkIsDanger() = assertEquals(
        Level.DANGER, level("+12025550102", "Congratulations! You have won a lottery prize of Rs 25 lakh. Claim now at bit.ly/xyz123")
    )

    @Test fun outgoingIsNeverChecked() = assertNull(ScamCheck.check("9000000004", "please share the OTP", incoming = false))

    // ---------- Security review (0.8.1) ----------

    @Test fun linkHidingRealSiteBehindAtSign() {
        val link = ScamCheck.links("Verify: https://www.sbi.co.in@sbi-secure-login.top/kyc").single()
        assertEquals("sbi-secure-login.top", link.host)
        assertTrue(ScamCheck.Risk.HIDDEN_HOST in link.kinds)
        assertEquals(Level.DANGER, level("9000000007", "Dear customer verify your account: https://www.sbi.co.in@evil.example.com/kyc"))
    }

    @Test fun lookalikeLettersAreFlagged() {
        // Cyrillic "а" in place of a Latin "a", and the punycode form of such a name.
        assertTrue(ScamCheck.Risk.LOOKALIKE in ScamCheck.links("https://pаytm.com/login").single().kinds)
        assertTrue(ScamCheck.Risk.LOOKALIKE in ScamCheck.links("https://xn--ptm-7cd.com/login").single().kinds)
        assertTrue(ScamCheck.links("https://www.amazon.in/orders").single().kinds.isEmpty())
    }

    @Test fun upperCaseSchemeStillOpensInABrowser() {
        assertEquals("https://www.youtube.com/watch?v=1", ScamCheck.links("HTTPS://www.youtube.com/watch?v=1").single().url)
        assertEquals("https://amazon.in", ScamCheck.links("see amazon.in").single().url)
    }

    @Test fun hostileLongMessagesNeverCrashAnyParser() {
        val nasty = listOf(
            "a.".repeat(5000), "a-".repeat(6000) + ".com", "www." + "b.".repeat(4000),
            "http://" + "x".repeat(20000), "Rs " + "1,".repeat(5000), "OTP " + "1 ".repeat(5000),
            "otp ".repeat(3000), "dear customer kyc ".repeat(800), "@".repeat(10000) + "a.com",
            "never share ".repeat(1500) + "your otp", "Rs.".repeat(5000), "₹".repeat(8000),
        )
        for (body in nasty) {
            val t = System.nanoTime()
            ScamCheck.check("9000000008", body)
            ScamCheck.links(body)
            Classifier.classify("9000000008", body, true, null)
            org.newsms.organizer.core.OtpExtractor.extract(body)
            org.newsms.organizer.core.MoneyParser.parse("AX-HDFCBK-S", body, 0L)
            val ms = (System.nanoTime() - t) / 1_000_000
            assertTrue("too slow (${ms} ms) for ${body.take(20)}…", ms < 3000)
        }
    }
}
