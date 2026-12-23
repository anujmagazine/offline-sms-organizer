package org.newsms.organizer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.newsms.organizer.core.MmsPdu
import org.newsms.organizer.core.MmsPduException
import java.io.ByteArrayOutputStream
import kotlin.random.Random

/** PDUs here are built byte by byte from the OMA MMS / WSP specs, independently of the parser. */
class MmsPduTest {
    private class B {
        val out = ByteArrayOutputStream()
        fun b(vararg v: Int) = apply { v.forEach { out.write(it) } }
        fun text(s: String) = apply { out.write(s.toByteArray(Charsets.UTF_8)); out.write(0) }
        fun bytes(a: ByteArray) = apply { out.write(a) }
        fun uintvar(v: Int) = apply {
            val groups = ArrayList<Int>()
            var x = v
            do { groups.add(0, x and 0x7F); x = x ushr 7 } while (x > 0)
            groups.forEachIndexed { i, g -> out.write(if (i < groups.size - 1) g or 0x80 else g) }
        }
        fun build(): ByteArray = out.toByteArray()
    }

    /** Value-length + content, for values shorter than 31 bytes. */
    private fun B.withLength(content: B) = apply { val c = content.build(); require(c.size <= 30); b(c.size); bytes(c) }

    private fun notificationInd(): ByteArray = B()
        .b(0x8C, 0x82)                                           // X-Mms-Message-Type: m-notification-ind
        .b(0x98).text("tx-123")                                  // X-Mms-Transaction-Id
        .b(0x8D, 0x92)                                           // X-Mms-MMS-Version 1.2
        .b(0x89).withLength(B().b(0x80).text("+15551234567/TYPE=PLMN")) // From: address-present
        .b(0x8A, 0x80)                                           // X-Mms-Message-Class: personal
        .b(0x8E, 0x02, 0x30, 0x39)                               // X-Mms-Message-Size: 12345
        .b(0x88, 0x05, 0x81, 0x03, 0x09, 0x3A, 0x80)             // X-Mms-Expiry: relative 604800 s
        .b(0x83).text("http://mmsc.example/abc")                 // X-Mms-Content-Location
        .build()

    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)

    private fun retrieveConf(): ByteArray {
        val smil = "<smil><body/></smil>".toByteArray()
        val text = "Hello group 😀".toByteArray(Charsets.UTF_8)
        val b = B()
            .b(0x8C, 0x84)                                       // m-retrieve-conf
            .b(0x98).text("tx-123")
            .b(0x8D, 0x92)
            .b(0x8B).text("msg-id-1")                            // Message-ID
            .b(0x85, 0x04, 0x6A, 0x00, 0x00, 0x00)               // Date: 0x6A000000 seconds
            .b(0x89).withLength(B().b(0x80).text("+15551234567/TYPE=PLMN"))
            .b(0x97).text("+15550001111/TYPE=PLMN")              // To (plain text)
            .b(0x97).withLength(B().b(0xEA).text("+15550002222/TYPE=PLMN")) // To (charset UTF-8)
            .b(0x96).withLength(B().b(0xEA).text("Trip 😀"))     // Subject (UTF-8)
            .b(0x84).withLength(                                 // Content-Type: multipart.related; type=smil; start=<smil>
                B().b(0xB3).b(0x89).text("application/smil").b(0x8A).text("<smil>")
            )
            .uintvar(3)
        // Part 1: SMIL, text media type, quoted Content-ID header.
        val p1 = B().text("application/smil").b(0xC0).text("\"<smil>").build()
        b.uintvar(p1.size).uintvar(smil.size).bytes(p1).bytes(smil)
        // Part 2: text/plain; charset=utf-8, Content-Location header.
        val p2 = B().withLength(B().b(0x83).b(0x81, 0xEA)).b(0x8E).text("text_0.txt").build()
        b.uintvar(p2.size).uintvar(text.size).bytes(p2).bytes(text)
        // Part 3: image/jpeg (well-known short form), Content-ID and Content-Location.
        val p3 = B().b(0x9E).b(0xC0).text("\"<img1>").b(0x8E).text("photo.jpg").build()
        b.uintvar(p3.size).uintvar(jpeg.size).bytes(p3).bytes(jpeg)
        return b.build()
    }

    @Test fun readsNotification() {
        val h = MmsPdu.parse(notificationInd()).headers
        assertEquals(MmsPdu.TYPE_NOTIFICATION_IND, h.messageType)
        assertEquals("tx-123", h.transactionId)
        assertEquals("+15551234567", h.from)
        assertEquals(12345L, h.messageSize)
        assertEquals("http://mmsc.example/abc", h.contentLocation)
    }

    @Test fun readsPictureGroupMessage() {
        val pdu = MmsPdu.parse(retrieveConf())
        val h = pdu.headers
        assertEquals(MmsPdu.TYPE_RETRIEVE_CONF, h.messageType)
        assertEquals("+15551234567", h.from)
        assertEquals(listOf("+15550001111", "+15550002222"), h.to)
        assertEquals("Trip 😀", h.subject)
        assertEquals(0x6A000000L, h.date)
        assertEquals("msg-id-1", h.messageId)
        assertEquals("application/vnd.wap.multipart.related", h.contentType)

        assertEquals(3, pdu.parts.size)
        val (smil, text, image) = pdu.parts
        assertTrue(smil.isSmil)
        assertEquals("smil", smil.contentId)
        assertTrue(text.isText)
        assertEquals(106, text.charset)
        assertEquals("Hello group 😀", text.text())
        assertEquals("text_0.txt", text.contentLocation)
        assertEquals("image/jpeg", image.contentType)
        assertEquals("img1", image.contentId)
        assertEquals("photo.jpg", image.contentLocation)
        assertArrayEquals(jpeg, image.data)
    }

    @Test fun skipsUnknownHeadersAndApplicationHeaders() {
        val pdu = B()
            .b(0x8C, 0x82).b(0x98).text("t")
            .text("X-Custom-Header").text("value")       // application header (text name)
            .b(0xA5).b(0x03, 1, 2, 3)                      // unknown well-known header with a short-length value
            .b(0xA6).text("some text")                     // unknown header with a text value
            .b(0xA7, 0x81)                                 // unknown header with a short-integer value
            .b(0x83).text("http://x/y")
            .build()
        assertEquals("http://x/y", MmsPdu.parse(pdu).headers.contentLocation)
    }

    @Test fun fromYouIsNull() {
        val pdu = B().b(0x8C, 0x80).b(0x89).withLength(B().b(0x81)).build() // insert-address-token
        assertNull(MmsPdu.parse(pdu).headers.from)
    }

    @Test fun writesNotifyResponse() {
        val expected = B().b(0x8C, 0x83).b(0x98).text("tx-123").b(0x8D, 0x92).b(0x95, 0x81).build()
        assertArrayEquals(expected, MmsPdu.notifyRespInd("tx-123"))
        // And it reads back.
        val h = MmsPdu.parse(expected).headers
        assertEquals(MmsPdu.TYPE_NOTIFYRESP_IND, h.messageType)
        assertEquals("tx-123", h.transactionId)
    }

    /** A damaged download must fail cleanly (MmsPduException), never crash with another error. */
    @Test fun damagedPdusFailCleanly() {
        val full = retrieveConf()
        for (n in 0 until full.size) {
            try { MmsPdu.parse(full.copyOf(n)) } catch (e: MmsPduException) { /* fine */ } catch (e: Exception) {
                fail("Truncated at $n: ${e.javaClass.simpleName}")
            }
        }
        val rnd = Random(7)
        repeat(3000) {
            val junk = ByteArray(rnd.nextInt(1, 200)) { rnd.nextInt(256).toByte() }
            if (rnd.nextBoolean()) { junk[0] = 0x8C.toByte(); if (junk.size > 1) junk[1] = 0x84.toByte() }
            try { MmsPdu.parse(junk) } catch (e: MmsPduException) { /* fine */ } catch (e: Exception) {
                fail("Random input $it: ${e.javaClass.simpleName}: ${e.message}")
            }
        }
    }

    @Test fun mutatedRealPdusNeverCrash() {
        val base = MmsPdu.notifyRespInd("T123456789") + byteArrayOf(0x84.toByte(), 0xB3.toByte(), 3, 0, 0, 0)
        val rnd = Random(7)
        repeat(20_000) {
            val b = base.copyOf(rnd.nextInt(1, base.size + 8))
            repeat(rnd.nextInt(1, 4)) { b[rnd.nextInt(b.size)] = rnd.nextInt(256).toByte() }
            try { MmsPdu.parse(b) } catch (e: MmsPduException) { /* expected */ } catch (e: Exception) {
                fail("Mutated input $it: ${e.javaClass.simpleName}")
            }
        }
    }
}
