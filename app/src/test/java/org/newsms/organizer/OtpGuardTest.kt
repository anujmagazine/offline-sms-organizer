package org.newsms.organizer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.newsms.organizer.core.OtpGuard

class OtpGuardTest {
    @Test fun normalOtpShowsCode() {
        assertEquals("OTP 739201 · HDFC", OtpGuard.title("739201", "HDFC", onCall = false, scamTitle = null))
        assertEquals("Never share this code", OtpGuard.subText("739201", false))
        assertTrue(OtpGuard.note("739201").contains("Never share"))
        assertEquals("", OtpGuard.lead("739201", false))
        assertNull(OtpGuard.collapsedText("739201", false))
    }

    @Test fun otpDuringCallWarnsAndKeepsCodeOutOfTitle() {
        val t = OtpGuard.title("739201", "HDFC", onCall = true, scamTitle = null)
        assertTrue(t.contains("On a call"))
        assertFalse(t.contains("739201"))
        assertTrue(OtpGuard.lead("739201", true).contains("hang up"))
        assertTrue(OtpGuard.collapsedText("739201", true)!!.contains("hang up"))
        assertNull(OtpGuard.subText("739201", true))
    }

    @Test fun scamTitleWins() {
        assertEquals("⚠ Looks like a scam · X", OtpGuard.title("1234", "X", true, "⚠ Looks like a scam · X"))
    }

    @Test fun nonOtpUnchangedEvenOnCall() {
        assertEquals("Mom", OtpGuard.title(null, "Mom", onCall = true, scamTitle = null))
        assertEquals("", OtpGuard.note(null))
        assertEquals("", OtpGuard.lead(null, true))
        assertNull(OtpGuard.collapsedText(null, true))
        assertNull(OtpGuard.subText(null, true))
    }
}
