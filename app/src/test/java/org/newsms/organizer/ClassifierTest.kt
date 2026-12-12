package org.newsms.organizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.newsms.organizer.core.Address
import org.newsms.organizer.core.Category
import org.newsms.organizer.core.Classifier
import org.newsms.organizer.core.OtpExtractor
import org.newsms.organizer.core.SenderRule

/** Synthetic Indian SMS examples (no real data). */
class ClassifierTest {

    private fun cat(address: String, body: String, incoming: Boolean = true, rule: SenderRule? = null) =
        Classifier.classify(address, body, incoming, rule).category

    // ---------- OTP ----------

    @Test fun otpSimple() = assertEquals("482913", OtpExtractor.extract("Your OTP is 482913. Do not share it with anyone."))

    @Test fun otpCodeFirst() =
        assertEquals("739201", OtpExtractor.extract("739201 is your verification code for Instagram."))

    @Test fun otpIgnoresAmount() = assertEquals(
        "482913",
        OtpExtractor.extract("OTP for txn of Rs 2000.00 at AMAZON on card XX4321 is 482913. Valid for 10 mins.")
    )

    @Test fun otpGoogleStyle() = assertEquals("582014", OtpExtractor.extract("G-582014 is your Google verification code."))

    @Test fun otpFourDigits() = assertEquals("4821", OtpExtractor.extract("Use 4821 as your login OTP for Swiggy."))

    @Test fun otpWithColon() = assertEquals("118274", OtpExtractor.extract("Dear Customer, OTP:118274 for login to NetBanking."))

    @Test fun noOtpInBankDebitWithWarning() = assertNull(
        OtpExtractor.extract(
            "Rs 500.00 debited from A/c XX1234 on 08-12-26 to VPA shop@okaxis. UPI Ref 600000000003. " +
                "Never share your OTP. Not you? Call 18001234"
        )
    )

    @Test fun noOtpInPromoCode() = assertNull(OtpExtractor.extract("Use code SAVE50 to get 50% off on your next order!"))

    @Test fun noOtpInPlainChat() = assertNull(OtpExtractor.extract("Meet at 1930 near gate 4"))

    @Test fun otpIgnoresDate() =
        assertEquals("903711", OtpExtractor.extract("OTP 903711 for your booking on 12/2026. Do not share."))

    // ---------- Categories ----------

    @Test fun otpCategory() = assertEquals(Category.OTP, cat("VM-HDFCBK-S", "Your OTP is 482913 for login."))

    @Test fun bankDebitIsTransaction() = assertEquals(
        Category.TRANSACTIONS,
        cat("AX-HDFCBK-S", "Rs 1,250.00 debited from A/c XX1234 on 08-Dec-26. Avl Bal Rs 45,000.")
    )

    @Test fun upiCreditIsTransaction() = assertEquals(
        Category.TRANSACTIONS,
        cat("JD-ICICIT-T", "Your A/c XX9876 is credited with INR 3,000.00 via UPI from ramesh@oksbi.")
    )

    @Test fun promotionalSuffix() = assertEquals(
        Category.PROMOTIONS,
        cat("VK-MYNTRA-P", "Flat 60% off on top brands! Shop now: https://example.com")
    )

    @Test fun promoWithoutSuffix() = assertEquals(
        Category.PROMOTIONS,
        cat("AD-BIGBZR", "MEGA SALE! Buy 1 Get 1 free this weekend. Hurry, limited period offer. T&C apply")
    )

    @Test fun deliveryUpdateIsTransaction() = assertEquals(
        Category.TRANSACTIONS,
        cat("VM-AMAZON-S", "Your order #402-1234 has been shipped and will be delivered tomorrow.")
    )

    @Test fun billDueIsTransaction() = assertEquals(
        Category.TRANSACTIONS,
        cat("BP-AIRTEL", "Your Airtel bill of Rs 599 is due on 15-Dec. Pay now to avoid late fee.")
    )

    @Test fun friendIsPersonal() = assertEquals(Category.PERSONAL, cat("+919000000001", "Reached home, call me when free"))

    @Test fun phoneSpam() = assertEquals(
        Category.SPAM,
        cat("+919000000016", "Congratulations! You have won a lottery prize of Rs 25 lakh. Claim now at bit.ly/xyz")
    )

    @Test fun kycScamIsSpam() = assertEquals(
        Category.SPAM,
        cat("9000000004", "Dear customer your KYC is pending and account will be blocked today. Update: http://tinyurl.com/abc")
    )

    @Test fun sentToFriendIsPersonal() = assertEquals(Category.PERSONAL, cat("9000000001", "On my way", incoming = false))

    @Test fun blockedSenderIsSpam() = assertEquals(
        Category.SPAM,
        cat("+919000000001", "Hi", rule = SenderRule("9000000001", null, blocked = true))
    )

    @Test fun userRuleWinsButOtpStaysOtp() {
        val rule = SenderRule("HDFCBK", Category.PERSONAL, blocked = false)
        assertEquals(Category.PERSONAL, cat("VM-HDFCBK-S", "Rs 100 debited from A/c XX1234", rule = rule))
        assertEquals(Category.OTP, cat("VM-HDFCBK-S", "Your OTP is 482913", rule = rule))
    }

    // ---------- Addresses ----------

    @Test fun phoneNumbersShareThread() {
        assertEquals("9000000001", Address.threadKey("+91 90000 00001"))
        assertEquals("9000000001", Address.threadKey("09000000001"))
        assertEquals("9000000001", Address.threadKey("9000000001"))
    }

    @Test fun dltHeadersShareThread() {
        assertEquals("HDFCBK", Address.threadKey("VM-HDFCBK-S"))
        assertEquals("HDFCBK", Address.threadKey("AX-HDFCBK"))
        assertEquals("HDFCBK", Address.threadKey("hdfcbk"))
        assertEquals('P', Address.dltSuffix("VK-MYNTRA-P"))
        assertNull(Address.dltSuffix("AX-HDFCBK"))
    }

    @Test fun replyRules() {
        assertEquals(true, Address.canReply("+919000000001"))
        assertEquals(true, Address.canReply("56767"))
        assertEquals(false, Address.canReply("VM-HDFCBK-S"))
    }

    @Test fun dedupKeyStable() {
        val a = Address.dedupKey("HDFCBK", 1733650000000, true, "hello")
        assertEquals(a, Address.dedupKey("HDFCBK", 1733650000000, true, "hello"))
        assert(a != Address.dedupKey("HDFCBK", 1733650000001, true, "hello"))
        assert(a != Address.dedupKey("HDFCBK", 1733650000000, false, "hello"))
        assert(a != Address.dedupKey("HDFCBK", 1733650000000, true, "hello!"))
    }
}
