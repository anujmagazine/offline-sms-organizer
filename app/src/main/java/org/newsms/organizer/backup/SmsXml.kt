package org.newsms.organizer.backup

import org.newsms.organizer.data.Msg
import org.newsms.organizer.data.RawSms
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.io.Writer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Reads and writes the widely used "SMS Backup & Restore" XML format:
 *
 * <smses count="2">
 *   <sms address="+919000000001" date="1733650000000" type="1" body="Hi" read="1" ... />
 * </smses>
 */
object SmsXml {

    class ParseStats {
        var declaredCount: Int = -1
        var mms: Int = 0
        var skipped: Int = 0
        var errors: Int = 0
    }

    /** Streams <sms> entries to [onSms]. Throws on a broken file; entries already delivered stay delivered. */
    fun parse(input: InputStream, parser: XmlPullParser, stats: ParseStats, onSms: (RawSms) -> Unit) {
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            // Real SMS backups never have a DOCTYPE. Refusing it rules out entity-expansion tricks.
            if (event == XmlPullParser.DOCDECL) throw java.io.IOException("unexpected DOCTYPE in backup file")
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "smses" -> stats.declaredCount = parser.getAttributeValue(null, "count")?.toIntOrNull() ?: -1
                    "mms" -> stats.mms++
                    "sms" -> {
                        try {
                            val raw = readSms(parser)
                            if (raw == null) stats.skipped++ else onSms(raw)
                        } catch (e: NumberFormatException) {
                            stats.errors++
                        }
                    }
                }
            }
            event = parser.nextToken()
        }
    }

    private fun readSms(p: XmlPullParser): RawSms? {
        fun attr(name: String): String? = p.getAttributeValue(null, name)?.takeIf { it != "null" }
        val address = attr("address")?.trim()
        val date = attr("date")?.toLong() ?: return null
        val type = attr("type")?.toInt() ?: return null
        if (address.isNullOrEmpty() || type == 3) return null // drafts and entries without a sender
        return RawSms(
            systemId = null,
            address = address,
            body = p.getAttributeValue(null, "body") ?: "",
            date = date,
            dateSent = attr("date_sent")?.toLongOrNull() ?: 0L,
            type = type,
            read = attr("read") != "0",
            subId = attr("sub_id")?.toIntOrNull() ?: -1,
        )
    }

    fun writeHeader(out: Writer, count: Int, backupDate: Long) {
        out.write("<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>\n")
        out.write("<!-- Exported by Offline SMS Organizer. Compatible with SMS Backup & Restore. -->\n")
        out.write("<smses count=\"$count\" backup_date=\"$backupDate\" type=\"full\">\n")
    }

    fun writeSms(out: Writer, m: Msg, contactName: String?) {
        val readable = SimpleDateFormat("d MMM yyyy h:mm:ss a", Locale.ENGLISH).format(Date(m.date))
        out.write("  <sms protocol=\"0\" address=\"")
        out.write(escape(m.address))
        out.write("\" date=\"${m.date}\" type=\"${m.type}\" subject=\"null\" body=\"")
        out.write(escape(m.body))
        out.write("\" toa=\"null\" sc_toa=\"null\" service_center=\"null\" read=\"${if (m.read) 1 else 0}\" status=\"-1\" locked=\"0\"")
        out.write(" date_sent=\"${m.dateSent}\" sub_id=\"${m.subId}\" readable_date=\"")
        out.write(escape(readable))
        out.write("\" contact_name=\"")
        out.write(escape(contactName ?: "(Unknown)"))
        out.write("\" />\n")
    }

    fun writeFooter(out: Writer) {
        out.write("</smses>\n")
    }

    /** XML attribute escaping. Line breaks are written as character references so they survive re-import. */
    fun escape(s: String): String {
        val sb = StringBuilder(s.length + 16)
        for (ch in s) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                '\n' -> sb.append("&#10;")
                '\r' -> sb.append("&#13;")
                '\t' -> sb.append("&#9;")
                else -> if (ch < ' ' || ch == '\uFFFE' || ch == '\uFFFF') sb.append('�') else sb.append(ch)
            }
        }
        return sb.toString()
    }
}
