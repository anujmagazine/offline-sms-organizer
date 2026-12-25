package org.newsms.organizer.core

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset

class MmsPduException(message: String) : Exception(message)

/**
 * Minimal reader and writer for MMS PDUs (OMA MMS encapsulation, WSP encoding): enough to receive
 * picture and group messages. Unknown headers are skipped, never guessed.
 */
object MmsPdu {
    const val TYPE_SEND_REQ = 0x80
    const val TYPE_NOTIFICATION_IND = 0x82
    const val TYPE_NOTIFYRESP_IND = 0x83
    const val TYPE_RETRIEVE_CONF = 0x84
    const val TYPE_DELIVERY_IND = 0x86

    /** X-Mms-Status values. */
    const val STATUS_RETRIEVED = 0x81
    const val STATUS_DEFERRED = 0x83

    /** MMS version 1.2, encoded as a short integer. */
    const val VERSION_1_2 = 0x92

    data class Headers(
        val messageType: Int,
        val transactionId: String? = null,
        val version: Int = VERSION_1_2,
        val contentLocation: String? = null,
        /** Sender's address without the "/TYPE=PLMN" suffix, or null when it is "you" (insert-address token). */
        val from: String? = null,
        val to: List<String> = emptyList(),
        val cc: List<String> = emptyList(),
        val subject: String? = null,
        /** Seconds since 1970. */
        val date: Long? = null,
        val messageSize: Long? = null,
        val messageId: String? = null,
        val contentType: String? = null,
        val retrieveStatus: Int? = null,
    ) {
        /** X-Mms-Retrieve-Status: 0xC0 and up are errors, so there is no message inside. */
        val isError: Boolean get() = retrieveStatus != null && retrieveStatus >= 0xC0
    }

    class Part(
        val contentType: String,
        /** IANA MIBenum, e.g. 106 for UTF-8. */
        val charset: Int?,
        val name: String?,
        val contentId: String?,
        val contentLocation: String?,
        val data: ByteArray,
    ) {
        val isText get() = contentType.equals("text/plain", ignoreCase = true)
        val isSmil get() = contentType.equals("application/smil", ignoreCase = true)
        fun text(): String = String(data, charsetFor(charset))
    }

    class Pdu(val headers: Headers, val parts: List<Part>)

    /** Parses a PDU. Malformed input (possibly from a stranger) always ends in MmsPduException, never a crash. */
    fun parse(bytes: ByteArray): Pdu = try {
        parseUnchecked(bytes)
    } catch (e: MmsPduException) {
        throw e
    } catch (e: RuntimeException) {
        throw MmsPduException("malformed: ${e.javaClass.simpleName}")
    }

    private fun parseUnchecked(bytes: ByteArray): Pdu {
        val r = Reader(bytes)
        var type = -1
        var txId: String? = null
        var version = VERSION_1_2
        var location: String? = null
        var from: String? = null
        val to = ArrayList<String>()
        val cc = ArrayList<String>()
        var subject: String? = null
        var date: Long? = null
        var size: Long? = null
        var messageId: String? = null
        var contentType: String? = null
        var retrieveStatus: Int? = null

        headers@ while (r.has()) {
            val field = r.u8()
            if (field < 0x80) { // application header: text name, text value
                r.back(); r.textString(); r.textString(); continue
            }
            when (field and 0x7F) {
                0x0C -> type = r.u8()
                0x18 -> txId = r.textString()
                0x0D -> version = r.u8()
                0x03 -> location = r.textString()
                0x09 -> from = r.fromValue()
                0x17 -> to += cleanAddress(r.encodedString())
                0x02 -> cc += cleanAddress(r.encodedString())
                0x16 -> subject = r.encodedString()
                0x0E -> size = r.integer()
                0x05 -> date = r.integer()
                0x0B -> messageId = r.textString()
                0x19 -> retrieveStatus = r.u8()
                0x04 -> { // Content-Type is always the last header; the body follows.
                    contentType = r.contentType().first
                    break@headers
                }
                else -> r.skipValue()
            }
        }
        if (type < 0) throw MmsPduException("no message type")
        val parts = when {
            contentType == null -> emptyList()
            contentType.startsWith("application/vnd.wap.multipart", ignoreCase = true) -> r.multipart()
            else -> listOf(Part(contentType, null, null, null, null, r.rest()))
        }
        return Pdu(
            Headers(type, txId, version, location, from, to, cc, subject, date, size, messageId, contentType, retrieveStatus),
            parts,
        )
    }

    /** M-NotifyResp.ind: tells the carrier the message was retrieved, so it stops re-sending the notification. */
    fun notifyRespInd(transactionId: String, status: Int = STATUS_RETRIEVED, version: Int = VERSION_1_2): ByteArray =
        ByteArrayOutputStream().apply {
            write(0x8C); write(TYPE_NOTIFYRESP_IND)
            write(0x98); write(transactionId.toByteArray(Charsets.US_ASCII)); write(0)
            write(0x8D); write(version or 0x80)
            write(0x95); write(status)
        }.toByteArray()

    /** "+919000000001/TYPE=PLMN" → "+919000000001". */
    fun cleanAddress(a: String): String = a.substringBefore("/TYPE=", a).trim()

    fun charsetFor(mib: Int?): Charset {
        val name = when (mib) {
            null, 0, 106 -> "UTF-8"
            3 -> "US-ASCII"
            4 -> "ISO-8859-1"
            5 -> "ISO-8859-2"
            6 -> "ISO-8859-3"
            7 -> "ISO-8859-4"
            8 -> "ISO-8859-5"
            9 -> "ISO-8859-6"
            10 -> "ISO-8859-7"
            11 -> "ISO-8859-8"
            12 -> "ISO-8859-9"
            17 -> "Shift_JIS"
            18 -> "EUC-JP"
            36 -> "EUC-KR"
            113 -> "GBK"
            1000, 1013 -> "UTF-16BE"
            1014 -> "UTF-16LE"
            1015 -> "UTF-16"
            2025 -> "GB2312"
            2026 -> "Big5"
            else -> "UTF-8"
        }
        return runCatching { Charset.forName(name) }.getOrDefault(Charsets.UTF_8)
    }

    private val wellKnownMedia = arrayOf(
        "*/*", "text/*", "text/html", "text/plain", "text/x-hdml", "text/x-ttml", "text/x-vCalendar", "text/x-vCard",
        "text/vnd.wap.wml", "text/vnd.wap.wmlscript", "text/vnd.wap.wta-event", "multipart/*", "multipart/mixed",
        "multipart/form-data", "multipart/byterantes", "multipart/alternative", "application/*", "application/java-vm",
        "application/x-www-form-urlencoded", "application/x-hdmlc", "application/vnd.wap.wmlc",
        "application/vnd.wap.wmlscriptc", "application/vnd.wap.wta-eventc", "application/vnd.wap.uaprof",
        "application/vnd.wap.wtls-ca-certificate", "application/vnd.wap.wtls-user-certificate",
        "application/x-x509-ca-cert", "application/x-x509-user-cert", "image/*", "image/gif", "image/jpeg",
        "image/tiff", "image/png", "image/vnd.wap.wbmp", "application/vnd.wap.multipart.*",
        "application/vnd.wap.multipart.mixed", "application/vnd.wap.multipart.form-data",
        "application/vnd.wap.multipart.byteranges", "application/vnd.wap.multipart.alternative", "application/xml",
        "text/xml", "application/vnd.wap.wbxml", "application/x-x968-cross-cert", "application/x-x968-ca-cert",
        "application/x-x968-user-cert", "text/vnd.wap.si", "application/vnd.wap.sic", "text/vnd.wap.sl",
        "application/vnd.wap.slc", "text/vnd.wap.co", "application/vnd.wap.coc", "application/vnd.wap.multipart.related",
        "application/vnd.wap.sia", "text/vnd.wap.connectivity-xml", "application/vnd.wap.connectivity-wbxml",
        "application/pkcs7-mime", "application/vnd.wap.hashed-certificate", "application/vnd.wap.signed-certificate",
        "application/vnd.wap.cert-response", "application/xhtml+xml", "application/wml+xml", "text/css",
        "application/vnd.wap.mms-message", "application/vnd.wap.rollover-certificate",
    )

    private fun mediaName(code: Int): String = wellKnownMedia.getOrNull(code) ?: "application/octet-stream"

    private class Reader(private val b: ByteArray, var p: Int = 0) {
        fun has() = p < b.size
        fun back() { p-- }
        fun peek(): Int = if (p < b.size) b[p].toInt() and 0xFF else throw MmsPduException("truncated")
        fun u8(): Int = peek().also { p++ }

        fun skip(n: Long) {
            if (n < 0 || p + n > b.size) throw MmsPduException("bad length")
            p += n.toInt()
        }

        fun uintvar(): Long {
            var v = 0L
            repeat(5) {
                val c = u8()
                v = (v shl 7) or (c and 0x7F).toLong()
                if (c and 0x80 == 0) return v
            }
            throw MmsPduException("bad uintvar")
        }

        fun valueLength(): Int {
            val c = u8()
            val n = when {
                c <= 30 -> c.toLong()
                c == 31 -> uintvar()
                else -> throw MmsPduException("bad value length")
            }
            if (p + n > b.size) throw MmsPduException("bad length")
            return n.toInt()
        }

        /** Text up to the NUL terminator, without a leading quote character. */
        fun textString(limit: Int = b.size): String = String(rawText(limit), Charsets.UTF_8)

        private fun rawText(limit: Int): ByteArray {
            if (p < limit && (peek() == 0x7F || peek() == 0x22)) p++
            val start = p
            while (p < limit && b[p].toInt() != 0) p++
            if (p >= limit) throw MmsPduException("unterminated text")
            val out = b.copyOfRange(start, p)
            p++ // NUL
            return out
        }

        fun longInt(): Long {
            val n = u8()
            if (n > 30) throw MmsPduException("bad long integer")
            var v = 0L
            repeat(n) { v = (v shl 8) or u8().toLong() }
            return v
        }

        fun integer(): Long = if (peek() >= 0x80) (u8() and 0x7F).toLong() else longInt()

        fun encodedString(): String {
            if (peek() > 31) return textString()
            val len = valueLength()
            val stop = p + len
            val charset = integer().toInt()
            val s = String(rawText(stop), charsetFor(charset))
            p = stop
            return s
        }

        fun fromValue(): String? {
            val len = valueLength()
            val stop = p + len
            val token = u8()
            val address = if (token == 0x80 && p < stop) cleanAddress(encodedString()) else null
            p = stop
            return address
        }

        /** Skips one value of any encoding. */
        fun skipValue() {
            val c = peek()
            when {
                c <= 30 -> { p++; skip(c.toLong()) }
                c == 31 -> { p++; skip(uintvar()) }
                c < 0x80 -> textString()
                else -> p++
            }
        }

        fun contentType(): Pair<String, Map<String, String>> {
            val c = peek()
            if (c >= 0x80) { p++; return mediaName(c and 0x7F) to emptyMap() }
            if (c > 31) return textString() to emptyMap()
            val len = valueLength()
            val stop = p + len
            val media = when {
                peek() >= 0x80 -> mediaName(u8() and 0x7F)
                peek() <= 30 -> mediaName(longInt().toInt())
                else -> textString(stop)
            }
            val params = params(stop)
            p = stop
            return media to params
        }

        fun params(stop: Int): Map<String, String> {
            val out = HashMap<String, String>()
            while (p < stop) {
                val c = u8()
                if (c >= 0x80) {
                    when (c and 0x7F) {
                        0x01 -> out["charset"] = if (peek() > 31 && peek() < 0x80) textString(stop) else integer().toString()
                        0x05, 0x17 -> out["name"] = textString(stop)
                        0x06, 0x18 -> out["filename"] = textString(stop)
                        0x09, 0x03 -> out["type"] = when {
                            peek() >= 0x80 -> mediaName(u8() and 0x7F)
                            peek() <= 30 -> mediaName(longInt().toInt())
                            else -> textString(stop)
                        }
                        0x0A, 0x19 -> out["start"] = textString(stop)
                        else -> skipValue()
                    }
                } else {
                    back()
                    val name = textString(stop).lowercase()
                    out[name] = if (peek() >= 0x80 || peek() <= 30) integer().toString() else textString(stop)
                }
            }
            return out
        }

        fun rest(): ByteArray = b.copyOfRange(p, b.size).also { p = b.size }

        fun multipart(): List<Part> {
            val count = uintvar()
            if (count > 1000) throw MmsPduException("too many parts")
            val parts = ArrayList<Part>()
            repeat(count.toInt()) {
                val headersLen = uintvar()
                val dataLen = uintvar()
                val headersStart = p
                val headersEnd = headersStart + headersLen
                if (headersEnd > b.size || headersEnd + dataLen > b.size) throw MmsPduException("bad part length")
                val (type, params) = contentType()
                var contentId: String? = null
                var contentLocation: String? = null
                var name = params["name"] ?: params["filename"]
                while (p < headersEnd) {
                    val f = u8()
                    if (f >= 0x80) {
                        when (f and 0x7F) {
                            0x40 -> contentId = textString(headersEnd.toInt())
                            0x0E -> contentLocation = textString(headersEnd.toInt())
                            0x2E, 0x45 -> { // Content-Disposition
                                val len = valueLength()
                                val stop = p + len
                                if (p < stop) { if (peek() >= 0x80) p++ else textString(stop) }
                                val dp = params(stop)
                                name = name ?: dp["filename"] ?: dp["name"]
                                p = stop
                            }
                            else -> skipValue()
                        }
                    } else {
                        back()
                        val header = textString(headersEnd.toInt())
                        val value = textString(headersEnd.toInt())
                        when {
                            header.equals("Content-ID", true) -> contentId = value
                            header.equals("Content-Location", true) -> contentLocation = value
                        }
                    }
                }
                p = headersEnd.toInt()
                val data = b.copyOfRange(p, p + dataLen.toInt())
                p += dataLen.toInt()
                parts += Part(
                    type, params["charset"]?.toIntOrNull(), name,
                    contentId?.trim()?.removePrefix("<")?.removeSuffix(">"), contentLocation ?: name, data,
                )
            }
            return parts
        }
    }
}
