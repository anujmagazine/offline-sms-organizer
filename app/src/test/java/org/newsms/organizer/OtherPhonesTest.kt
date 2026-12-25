package org.newsms.organizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.newsms.organizer.core.Address
import org.newsms.organizer.core.AppFiles
import org.newsms.organizer.core.EventInfo
import org.newsms.organizer.core.EventKind
import org.newsms.organizer.core.EventMath
import org.newsms.organizer.core.EventMsg
import org.newsms.organizer.core.EventStatus
import org.newsms.organizer.core.MmsPdu
import org.newsms.organizer.core.OtpExtractor
import org.newsms.organizer.core.PhoneTips
import org.newsms.organizer.core.ScamCheck
import org.newsms.organizer.core.ScamCheck.Risk
import org.newsms.organizer.data.Attachments
import org.newsms.organizer.notify.MmsRetry
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Problems found in the review before the open-source announcement. All messages are made up. */
class OtherPhonesTest {
    private fun link(body: String) = ScamCheck.links(body).single()

    @Test fun otpFollowedByPunctuation() {
        for (body in listOf(
            "Your OTP is 482913, valid for 10 minutes.",
            "482913: your verification code",
            "OTP 482913- do not share it with anyone",
            "Use OTP 482913/ to log in",
            "Your OTP is 482913.",
            "482913 is your OTP",
            "<#> 482913 is your code. AbCdEfGhIjK",
            "Your OTP No. 482913",
            "OTP:482913",
        )) assertEquals(body, "482913", OtpExtractor.extract(body))
    }

    @Test fun numbersThatAreNotOtpsStayOut() {
        for (body in listOf(
            "OTP was used for Rs 12,3456 today",
            "Never share your OTP. Visit on 08-12-2026",
            "Never share OTP. Order 1234/5678 shipped",
        )) assertNull(body, OtpExtractor.extract(body))
    }

    @Test fun backslashCannotHideTheRealWebsite() {
        // Browsers read "\" as "/", so this opens evil-login.com.
        val l = link("Update now https://evil-login.com\\@sbi.co.in/kyc")
        assertEquals("evil-login.com", l.host)
    }

    @Test fun appFilesAreSpottedHoweverTheLinkIsWritten() {
        for (u in listOf("HTTPS://EVIL-SITE.COM/X.APK", "https://evil-site.com/x.apk#a", "https://evil-site.com/get?file=x.apk&a=1", "https://evil-site.com./x.apk"))
            assertTrue(u, Risk.APP_FILE in link("Install $u").kinds)
    }

    @Test fun trailingDotAndNumberHostsDoNotDodgeTheChecks() {
        assertTrue(Risk.SHORT_LINK in link("see https://bit.ly./abc").kinds)
        assertTrue(Risk.ODD_ENDING in link("see https://kyc-help.xyz./abc").kinds)
        assertTrue(Risk.NUMBER_ADDRESS in link("see http://0x7f.0x1/abc").kinds)
    }

    @Test fun genuineSitesAreNotCalledFake() {
        for (u in listOf("https://fastag.hdfcbank.com/pay", "https://mahatrafficechallan.gov.in/pay", "https://www.jiomart.com/x", "https://www.sbilife.co.in/x", "https://airtel.bank.in/x"))
            assertTrue(u, Risk.FAKE_BRAND !in link("Open $u").kinds)
        assertTrue(Risk.FAKE_BRAND in link("Open https://hdfcbank.com.verify-id.com/x").kinds)
        assertNotNull(ScamCheck.check("9000000002", "Dear customer your SBI account is blocked, update KYC http://sbi-kyc.xyz/a"))
    }

    @Test fun pastedNumbersWithInvisibleMarksWork() {
        val tidy = Address.tidyInput("\u202A+91\u00A090000\u201100001\u202C")
        assertEquals("+91 90000-00001", tidy)
        assertTrue(Address.canReply(tidy))
        assertEquals("9000000001", Address.tidyInput("९०००००००01"))
    }

    @Test fun appFilesAreFoundByWhatIsInside() {
        assertTrue(AppFiles.looksLikeApp("application/vnd.android.package-archive; x=1", null))
        // A vague type would offer Android's app installer.
        assertEquals("application/octet-stream", AppFiles.safeType("application/*"))
        assertEquals("application/octet-stream", AppFiles.safeType("*/*"))
        assertEquals("image/jpeg", AppFiles.safeType("Image/JPEG"))
        fun zip(name: String) = File.createTempFile("att", ".bin").apply {
            deleteOnExit()
            ZipOutputStream(outputStream()).use { it.putNextEntry(ZipEntry(name)); it.write(1); it.closeEntry() }
        }
        assertTrue(AppFiles.containsApp(zip("AndroidManifest.xml")))
        assertTrue(AppFiles.containsApp(zip("base.apk")))
        assertFalse(AppFiles.containsApp(zip("notes.txt")))
        assertFalse(AppFiles.containsApp(File.createTempFile("att", ".bin").apply { deleteOnExit(); writeText("plain") }))
    }

    @Test fun pictureMessageErrorsAreNotTreatedAsMessages() {
        fun conf(status: Int) = MmsPdu.parse(byteArrayOf(0x8C.toByte(), 0x84.toByte(), 0x99.toByte(), status.toByte())).headers
        assertTrue(conf(0xE4).isError)
        assertFalse(conf(0x80).isError)
        assertEquals(listOf(5L, 20L, 80L, 320L), (1..4).map { MmsRetry.delayMinutes(it) })
    }

    @Test fun tipsForOtherPhoneMakers() {
        for (m in listOf("samsung", "Xiaomi", "OnePlus", "vivo", "HONOR")) assertNotNull(m, PhoneTips.background(m))
        assertNull(PhoneTips.background("Google"))
    }

    @Test fun codesInTwoHalvesAreFound() {
        assertEquals("123456", OtpExtractor.extract("Your WhatsApp code: 123-456. Don't share this code with others"))
        assertEquals("123456", OtpExtractor.extract("Your verification code is 123 456"))
        assertNull(OtpExtractor.extract("Your code: 123-456-7890"))
        assertNull(OtpExtractor.extract("Verify your address. PIN code 560 001"))
        assertNull(OtpExtractor.extract("Verify your order. Promo code 100 200"))
    }

    @Test(timeout = 20_000) fun hugeTextDoesNotStallTheChecks() {
        val texts = listOf("otp 1234, ".repeat(100_000), "share " + "your ".repeat(200_000) + "otp", "thank you for " + "your ".repeat(200_000), "a.b".repeat(300_000))
        for (t in texts) {
            OtpExtractor.extract(t)
            ScamCheck.check("9000000002", t)
            org.newsms.organizer.core.MoneyParser.parse("VM-HDFCBK-S", t, 1_733_650_000_000)
        }
    }

    @Test fun twoLegsWithoutPnrGetSeparateKeys() {
        fun leg(id: Long, ref: String?, number: String, kind: EventKind) = EventMsg(
            id, "X", "VM-TRAVEL-S", 1_733_650_000_000,
            EventInfo(kind, EventStatus.BOOKED, ref, number, 20_100, 600, null, null, null),
        )
        for (kind in listOf(EventKind.FLIGHT, EventKind.TRAIN)) for (ref in listOf(null, "PNR001")) {
            val events = EventMath.resolve(listOf(leg(1, ref, "11111", kind), leg(1, ref, "22222", kind)))
            assertEquals(2, events.size)
            assertEquals("$kind $ref", 2, events.map { it.key }.toSet().size)
        }
    }

    @Test fun aSenderNameWithACommaIsNotAGroup() {
        assertTrue(Attachments.isGroupAddress("+919000000001, +919000000002"))
        assertFalse(Attachments.isGroupAddress("SBI,KYC"))
        assertFalse(Attachments.isGroupAddress("9000000001,"))
    }
}
