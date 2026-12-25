package org.newsms.organizer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.newsms.organizer.backup.Backup
import org.newsms.organizer.backup.SmsXml
import org.newsms.organizer.core.Category
import org.newsms.organizer.data.LocalDb
import org.newsms.organizer.data.MessageStore
import org.newsms.organizer.data.RawSms
import org.newsms.organizer.data.SmsType
import org.newsms.organizer.data.Source
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.StringWriter

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class StoreAndBackupTest {
    private lateinit var db: LocalDb
    private lateinit var store: MessageStore

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = LocalDb(ctx, null) // in-memory
        store = MessageStore(db)
    }

    @After fun tearDown() = db.close()

    private fun raw(address: String, body: String, date: Long, type: Int = SmsType.INBOX, systemId: Long? = null, read: Boolean = true) =
        RawSms(systemId, address, body, date, date - 1000, type, read, 1)

    private fun insert(vararg r: RawSms, source: Int = Source.PHONE) =
        store.insertAll(r.map { store.buildMsg(it, source, null) })

    @Test fun insertsAndPreservesFields() {
        val res = insert(raw("+919000000001", "Hello there", 1733650000123, systemId = 55))
        assertEquals(1, res.inserted)
        val m = store.threadMessages("9000000001").single()
        assertEquals("+919000000001", m.address)
        assertEquals("Hello there", m.body)
        assertEquals(1733650000123, m.date)          // exact timestamp kept
        assertEquals(1733649999123, m.dateSent)
        assertEquals(SmsType.INBOX, m.type)
        assertEquals(55L, m.systemId)
        assertEquals(1, m.subId)
        assertEquals(Category.PERSONAL, m.category)
    }

    @Test fun findsNewUnreadThreadsForNotifications() {
        val now = 1_800_000_000_000L
        insert(raw("+919000000001", "old unread", now - 3_600_000, read = false, systemId = 1))
        val before = store.maxId()
        insert(
            raw("+919000000001", "new unread", now, read = false, systemId = 2),
            raw("VM-HDFCBK", "Your OTP is 482913. Do not share.", now, read = false, systemId = 3),
            raw("+918888888888", "already read", now, read = true, systemId = 4),
            raw("+917777777777", "sent by me", now, type = SmsType.SENT, read = false, systemId = 5),
            raw("+916666666666", "too old to notify", now - 3_600_000, read = false, systemId = 6),
        )
        insert(raw("+919999999999", "blocked sender", now, read = false, systemId = 7))
        store.setBlocked("9999999999", true) // re-sorts the conversation into Spam

        val threads = store.newUnreadThreads(before, since = now - 60_000)
        assertEquals(setOf("9000000001", "HDFCBK"), threads.toSet())
        assertEquals(listOf(1L, 2L), store.unreadSystemIds("9000000001").sorted())

        store.markThreadRead("9000000001")
        assertTrue(store.unreadSystemIds("9000000001").isEmpty())
        assertEquals(listOf("HDFCBK"), store.newUnreadThreads(before, since = now - 60_000))
    }

    @Test fun moneySummaryAndBillsFromStoredMessages() {
        val money = org.newsms.organizer.data.MoneyStore(db)
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.of(2026, 12, 10)
        fun at(d: Int, h: Int = 10) = today.withDayOfMonth(d).atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
        insert(
            raw("VM-HDFCBK", "Rs.500.00 debited from A/c XX1234 on 03-12-26 to VPA swiggy@icici (UPI Ref No 1). Avl Bal Rs 9,500", at(3), read = false, systemId = 1),
            raw("VM-HDFCBK", "Your A/c XX1234 is credited with INR 85,000.00 on 01-12-2026 by NEFT from ACME LTD. Avl Bal INR 95,000", at(1), systemId = 2),
            raw("VK-AIRTEL", "Your Airtel postpaid bill of Rs.799 is generated. Pay by 20/12/2026 to avoid late fee.", at(5), systemId = 3),
            raw("VM-BESCOM", "Your BESCOM electricity bill of Rs 1,234 is due on 15-12-2026.", at(4), systemId = 4),
            raw("VM-BESCOM", "Thank you for your payment of Rs 1,234 towards BESCOM account 9000000015.", at(6), systemId = 5),
            raw("+919000000001", "I paid Rs 300 for the cab", at(5), systemId = 6),
            raw("VM-HDFCBK", "Rs 250 spent on card XX4321 at UBER INDIA on 07-12-26", at(7), systemId = 7),
        )
        money.indexNew()
        val start = at(1, 0); val end = today.plusMonths(1).withDayOfMonth(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val s = money.summary(start, end)
        assertEquals(75_000L, s.spentPaise)       // 500 + 250, not the friend's message
        assertEquals(8_500_000L, s.receivedPaise)

        val bills = money.openBills(today.toEpochDay())
        assertEquals(listOf("AIRTEL"), bills.map { it.threadKey }) // BESCOM was paid (biller confirmed)

        money.markPaid(bills.single().messageId)
        assertTrue(money.openBills(today.toEpochDay()).isEmpty())

        val uber = s.txns.first { it.merchant == "UBER INDIA" }
        money.hide(uber.messageId)
        assertEquals(50_000L, money.summary(start, end).spentPaise)

        store.setThreadCategory("HDFCBK", Category.PERSONAL) // you moved the bank out of Transactions
        assertEquals(0L, money.summary(start, end).spentPaise)
        assertEquals(0, money.indexNew()) // nothing new to read
    }

    @Test fun oldOtpsAreArchivedNotDeleted() {
        val day = 86_400_000L
        val now = 1_800_000_000_000L
        insert(
            raw("VM-HDFCBK", "482913 is your OTP for login. Do not share it.", now - 10 * day, read = false, systemId = 1),
            raw("VM-HDFCBK", "551177 is your OTP for payment. Do not share it.", now - 1 * day, read = false, systemId = 2),
            raw("VM-HDFCBK", "Rs 500 debited from A/c XX1234 on 01-01-27", now - 10 * day, systemId = 3),
            raw("+919000000001", "Old chat from a friend", now - 30 * day, systemId = 4),
        )
        val cutoff = now - 7 * day
        assertEquals(1, store.countArchivableOtps(cutoff))
        assertEquals(1, store.archiveOldOtps(cutoff))

        // Hidden from the thread, the OTP tab, unread counts and search, but still stored.
        assertEquals(listOf(3L, 2L), store.threadMessages("HDFCBK").map { it.systemId }) // oldest first
        assertEquals(1, store.unreadCounts()[Category.OTP])
        assertTrue(store.search("482913").isEmpty())
        assertEquals(4, store.count())
        assertEquals(listOf(1L), store.archivedMessages().map { it.systemId })
        var exported = 0
        store.forEachMessage { exported++ }
        assertEquals(4, exported) // backups still include archived messages

        // Restoring brings it back, and it is not archived again.
        store.restore(store.archivedMessages().map { it.id })
        assertEquals(0, store.archivedCount())
        assertEquals(0, store.archiveOldOtps(cutoff))
        assertEquals(3, store.threadMessages("HDFCBK").size)
    }

    @Test fun pictureAndGroupMessagesAreStored() {
        val t = 1_800_000_000_000L
        val photo = RawSms(null, "+919000000001", "", t, t, SmsType.INBOX, false, -1, mmsId = 7, attachments = "image/jpeg")
        val group = RawSms(null, "+919000000001, +919000000002", "Dinner at 8? Rs 500 each", t + 1000, t, SmsType.INBOX, false, -1,
            mmsId = 8, attachments = "image/png,video/mp4", sender = "+919000000002", threadKey = "g:42")
        assertEquals(2, insert(photo, group).inserted)
        assertEquals(0, insert(photo, group).inserted) // a second sync adds nothing

        // The photo joins the sender's normal conversation; the group gets its own.
        val one = store.threadMessages("9000000001").single()
        assertEquals(7L, one.mmsId)
        assertEquals("📷 Photo", one.displayText)
        val g = store.threadMessages("g:42").single()
        assertTrue(g.isGroup)
        assertEquals("+919000000002", g.sender)
        assertEquals(Category.PERSONAL, g.category) // group chats are people, even with "Rs" in them
        assertEquals("📷 Photo +1 · Dinner at 8? Rs 500 each", g.displayText)
        assertEquals("image/png,video/mp4", store.conversations(Category.PERSONAL).first { it.threadKey == "g:42" }.attachments)
        assertEquals(g.id, store.messageByMmsId(8)?.id)
        assertEquals(listOf(8L), store.unreadMmsIds("g:42"))
        assertEquals(listOf(7L), store.mmsRefsForThread("9000000001").map { it.systemId })
        assertEquals(0, store.smsCount()) // XML backups hold SMS only
    }

    @Test fun duplicatesAreSkipped() {
        val r = raw("VM-HDFCBK-S", "Rs 100 debited from A/c XX1234", 1733650000000)
        assertEquals(1, insert(r).inserted)
        val again = insert(r)
        assertEquals(0, again.inserted)
        assertEquals(1, again.duplicates)
        assertEquals(1, store.count())
    }

    @Test fun phoneScanAfterBackupImportBackfillsPhoneId() {
        insert(raw("VM-HDFCBK-S", "Rs 100 debited", 1733650000000), source = Source.BACKUP_FILE)
        val res = insert(raw("VM-HDFCBK-S", "Rs 100 debited", 1733650000000, systemId = 900))
        assertEquals(1, res.duplicates)
        assertEquals(900L, store.threadMessages("HDFCBK").single().systemId)
    }

    @Test fun sameTextDifferentTimesAreKept() {
        insert(raw("+919000000001", "ok", 1000), raw("+919000000001", "ok", 2000), raw("+919000000001", "ok", 2000, SmsType.SENT))
        assertEquals(3, store.count())
    }

    @Test fun deletedMessagesDoNotComeBack() {
        val r = raw("+919000000001", "delete me", 5000)
        insert(r)
        val id = store.threadMessages("9000000001").single().id
        store.deleteMessages(listOf(id))
        assertEquals(0, store.count())
        val res = insert(r)
        assertEquals(1, res.previouslyDeleted)
        assertEquals(0, store.count())
    }

    @Test fun conversationsGroupAndCountUnread() {
        insert(
            raw("VM-HDFCBK-S", "Rs 100 debited from A/c XX1", 1000, read = false),
            raw("AX-HDFCBK", "Your OTP is 482913", 2000, read = false),
            raw("+919000000001", "hi", 3000, read = true),
        )
        val all = store.conversations(null)
        assertEquals(listOf("9000000001", "HDFCBK"), all.map { it.threadKey })
        assertEquals(2, all.first { it.threadKey == "HDFCBK" }.unread)
        assertEquals(1, store.conversations(Category.OTP).size)
        assertEquals("482913", store.conversations(Category.OTP).single().otp)
        val unread = store.unreadCounts()
        assertEquals(2, unread[null])
        store.markThreadRead("HDFCBK")
        assertEquals(0, store.unreadCounts()[null])
    }

    @Test fun searchFindsWordBeginnings() {
        insert(raw("VM-HDFCBK-S", "Rs 100 debited from HDFC Bank account", 1000), raw("+919000000001", "dinner at 8?", 2000))
        assertEquals(1, store.search("hdf").size)
        assertEquals(1, store.search("dinner").size)
        assertEquals(0, store.search("pizza").size)
        assertEquals(0, store.search("  ").size)
    }

    @Test fun categoryRuleAndBlocking() {
        insert(raw("+919000000001", "hello", 1000), raw("+919000000001", "Your OTP is 482913", 2000))
        store.setThreadCategory("9000000001", Category.TRANSACTIONS)
        val cats = store.threadMessages("9000000001").map { it.category }
        assertEquals(listOf(Category.TRANSACTIONS, Category.OTP), cats)
        store.setBlocked("9000000001", true)
        assertTrue(store.threadMessages("9000000001").all { it.category == Category.SPAM })
        assertEquals(listOf("9000000001"), store.blockedSenders())
        store.setBlocked("9000000001", false)
        assertEquals(listOf(Category.TRANSACTIONS, Category.OTP), store.threadMessages("9000000001").map { it.category })
    }

    // ---------- XML backup ----------

    private val sampleBackup = """
        <?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
        <smses count="4" backup_set="x" backup_date="1733650000000" type="full">
          <sms protocol="0" address="+919000000001" date="1733650000123" type="1" subject="null" body="Line one&#10;Line two &amp; &lt;three&gt; &#55357;&#56832;" toa="null" sc_toa="null" service_center="null" read="1" status="-1" locked="0" date_sent="1733649999000" sub_id="2" readable_date="8 Dec 2024" contact_name="Ravi" />
          <sms protocol="0" address="VM-HDFCBK-S" date="1733650000999" type="1" subject="null" body="Your OTP is 482913" read="0" status="-1" locked="0" date_sent="0" />
          <sms protocol="0" address="+919000000001" date="1733650100000" type="2" body="Thanks!" read="1" />
          <sms protocol="0" address="" date="1733650200000" type="3" body="draft" read="1" />
          <mms date="1733650300000" msg_box="1" address="+919000000001"><parts><part ct="text/plain" text="pic" /></parts></mms>
        </smses>
    """.trimIndent()

    @Test fun importsBackupFile() {
        val s = Backup.importStream(store, ByteArrayInputStream(sampleBackup.toByteArray()))
        assertNull(s.failure)
        assertEquals(3, s.result.inserted)
        assertEquals(1, s.skippedMms)
        assertEquals(1, s.skippedOther)
        val thread = store.threadMessages("9000000001")
        assertEquals("Line one\nLine two & <three> 😀", thread[0].body)
        assertEquals(1733650000123, thread[0].date)
        assertEquals(2, thread[0].subId)
        assertEquals(SmsType.SENT, thread[1].type)
        assertEquals(Category.OTP, store.threadMessages("HDFCBK").single().category)
        assertEquals(false, store.threadMessages("HDFCBK").single().read)
    }

    @Test fun importingSameFileTwiceAddsNothing() {
        Backup.importStream(store, ByteArrayInputStream(sampleBackup.toByteArray()))
        val second = Backup.importStream(store, ByteArrayInputStream(sampleBackup.toByteArray()))
        assertEquals(0, second.result.inserted)
        assertEquals(3, second.result.duplicates)
        assertEquals(3, store.count())
    }

    @Test fun exportThenImportRoundTripsExactly() {
        Backup.importStream(store, ByteArrayInputStream(sampleBackup.toByteArray()))
        insert(raw("+919000000001", "Tabs\tand \"quotes\" 'single' \r\n end", 1733650400000))
        val out = StringWriter()
        SmsXml.writeHeader(out, store.count(), 0)
        store.forEachMessage { SmsXml.writeSms(out, it, null) }
        SmsXml.writeFooter(out)

        val freshDb = LocalDb(ApplicationProvider.getApplicationContext(), null)
        val fresh = MessageStore(freshDb)
        val s = Backup.importStream(fresh, ByteArrayInputStream(out.toString().toByteArray(Charsets.UTF_8)))
        assertNull(s.failure)
        assertEquals(store.count(), fresh.count())
        val before = mutableListOf<String>()
        store.forEachMessage { before += "${it.address}|${it.date}|${it.type}|${it.body}|${it.read}|${it.subId}" }
        val after = mutableListOf<String>()
        fresh.forEachMessage { after += "${it.address}|${it.date}|${it.type}|${it.body}|${it.read}|${it.subId}" }
        assertEquals(before.sorted(), after.sorted())
        freshDb.close()
    }

    /** Same path the app uses for protected backups: XML → gzip → encrypt, and back. */
    @Test fun protectedBackupRoundTripsAndNeedsThePassword() {
        Backup.importStream(store, ByteArrayInputStream(sampleBackup.toByteArray()))
        val params = org.newsms.organizer.core.BackupCrypto.newParams(10_000)
        val key = org.newsms.organizer.core.BackupCrypto.deriveKey("my backup pw".toCharArray(), params)
        val file = java.io.ByteArrayOutputStream()
        java.io.OutputStreamWriter(java.util.zip.GZIPOutputStream(org.newsms.organizer.core.BackupCrypto.encrypt(file, key, params)), Charsets.UTF_8).use { w ->
            SmsXml.writeHeader(w, store.count(), 0)
            store.forEachMessage { SmsXml.writeSms(w, it, null) }
            SmsXml.writeFooter(w)
        }
        val bytes = file.toByteArray()
        assertTrue(!String(bytes, Charsets.ISO_8859_1).contains("smses"))

        fun openWith(pw: String): java.io.InputStream {
            val input = ByteArrayInputStream(bytes)
            val header = org.newsms.organizer.core.BackupCrypto.readHeader(input)
            val k = org.newsms.organizer.core.BackupCrypto.deriveKey(pw.toCharArray(), header.params)
            return java.util.zip.GZIPInputStream(org.newsms.organizer.core.BackupCrypto.decrypt(input, k, header))
        }
        val freshDb = LocalDb(ApplicationProvider.getApplicationContext(), null)
        val fresh = MessageStore(freshDb)
        val s = Backup.importStream(fresh, openWith("my backup pw"))
        assertNull(s.failure)
        assertEquals(store.count(), fresh.count())
        try { openWith("wrong pw"); org.junit.Assert.fail("wrong password accepted") }
        catch (e: org.newsms.organizer.core.BackupPasswordException) { }
        freshDb.close()
    }

    @Test fun keepsOnlyTheNewestBackupsAndNothingElse() {
        val names = listOf(
            "sms-backup-2026-11-29-0900.xml", "sms-backup-2026-12-06-0900.osmsbackup", "sms-backup-2026-12-13-0900.osmsbackup",
            "sms-backup-2026-12-20-0900.osmsbackup", "sms-backup-2026-11-22-0900.xml",
            "holiday-photos.jpg", "sms-backup-notes.txt", "sms-backup-2026-12-01-0900 (1).xml", "other-app-backup.zip",
            "sms-backup-2026-12-01-0900.zip",
        )
        assertEquals( // the "(1)" copy is one of ours (Android adds it when a name is taken), so it counts too
            setOf("sms-backup-2026-11-29-0900.xml", "sms-backup-2026-11-22-0900.xml", "sms-backup-2026-12-01-0900 (1).xml"),
            Backup.oldBackupsToRemove(names, keep = 3),
        )
        assertTrue(Backup.oldBackupsToRemove(names, keep = 0).isEmpty()) // "All"
        assertTrue(Backup.oldBackupsToRemove(names, keep = 8).isEmpty())
    }

    @Test fun damagedFileKeepsWhatWasRead() {
        val broken = sampleBackup.substringBefore("<sms protocol=\"0\" address=\"+919000000001\" date=\"1733650100000\"") + "<sms address=\"x"
        val s = Backup.importStream(store, ByteArrayInputStream(broken.toByteArray()))
        assertNotNull(s.failure)
        assertEquals(2, s.result.inserted)
    }

    @Test fun largeImportIsFast() {
        val sb = StringBuilder("<?xml version='1.0' encoding='UTF-8' ?>\n<smses count=\"20000\">\n")
        for (i in 0 until 20000) {
            sb.append("<sms address=\"+9190000${(i % 300).toString().padStart(5, '0')}\" date=\"${1700000000000 + i}\" type=\"${if (i % 3 == 0) 2 else 1}\" body=\"Message number $i\" read=\"1\" />\n")
        }
        sb.append("</smses>")
        val start = System.currentTimeMillis()
        val s = Backup.importStream(store, ByteArrayInputStream(sb.toString().toByteArray()))
        val ms = System.currentTimeMillis() - start
        assertEquals(20000, s.result.inserted)
        assertEquals(300, store.conversations(null).size)
        println("Imported 20,000 messages in $ms ms")
        assertTrue("import too slow: $ms ms", ms < 60_000)
    }

    // ---------- Security review (0.8.1) ----------

    @Test fun backupWithDoctypeIsRefusedNotExpanded() {
        val bomb = """<?xml version="1.0"?>
            <!DOCTYPE smses [ <!ENTITY a "aaaaaaaaaa"> <!ENTITY b "&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;"> <!ENTITY c "&b;&b;&b;&b;&b;&b;&b;&b;&b;&b;"> ]>
            <smses count="1"><sms address="9000000001" date="1733650000000" type="1" body="&c;" read="1" /></smses>"""
        val s = Backup.importStream(store, ByteArrayInputStream(bomb.toByteArray()))
        assertNotNull(s.failure)
        assertEquals(0, s.result.inserted)
    }

    @Test fun appFilesInPictureMessagesAreBlocked() {
        assertTrue(org.newsms.organizer.ui.isAppFile(org.newsms.organizer.sms.MmsPart(1, "application/vnd.android.package-archive", null, null)))
        assertTrue(org.newsms.organizer.ui.isAppFile(org.newsms.organizer.sms.MmsPart(2, "application/octet-stream", "Bank-KYC.APK", null)))
        assertEquals(false, org.newsms.organizer.ui.isAppFile(org.newsms.organizer.sms.MmsPart(3, "image/jpeg", "photo.jpg", null)))
    }

    // ---------- Pre-announcement review (0.9.2) ----------

    @Test fun searchFindsAmountsAndIndianScripts() {
        insert(
            raw("VM-HDFCBK", "Paid \u20B9500 to the milkman", 1000),
            raw("+919000000001", "नमस्ते, कल मिलते हैं", 2000),
            raw("+919000000002", "Nothing to see", 3000),
        )
        assertEquals("HDFCBK", store.search("500").single().threadKey)
        assertEquals("9000000001", store.search("नमस्ते").single().threadKey)
        assertEquals("9000000001", store.search("मिलते कल").single().threadKey)
        assertEquals("9000000002", store.search("noth").single().threadKey)
        assertTrue(store.search("%").isEmpty())
    }

    @Test fun deletingNeedsMatchingDateBecauseAndroidReusesIds() {
        insert(raw("+919000000001", "old", 1111, systemId = 100))
        val refs = store.deleteThread("9000000001")
        assertEquals(listOf(org.newsms.organizer.data.PhoneRef(100, 1111)), refs)
        assertEquals("(_id = 100 AND date = 1111)", org.newsms.organizer.sms.PhoneSms.deleteSelection(refs))
    }

    @Test fun newMessageWithAReusedPhoneIdIsStillStored() {
        insert(raw("+919000000001", "first", 1111, systemId = 100))
        assertEquals(1, insert(raw("+919000000002", "second", 2222, systemId = 100)).inserted)
        assertEquals(2, store.count())
    }

    @Test fun deletingAConversationKeepsArchivedOtps() {
        insert(raw("VM-HDFCBK", "Your OTP is 482913. Do not share.", 1000), raw("VM-HDFCBK", "Rs 500 debited from a/c XX1234", 9000))
        assertEquals(1, store.archiveOldOtps(5000))
        store.deleteThread("HDFCBK")
        assertEquals(1, store.archivedCount())
        assertTrue(store.threadMessages("HDFCBK").isEmpty())
    }

    private val scamText = "Dear customer your electricity will be disconnected tonight. Update now: http://bill-pay.xyz/a.apk"

    @Test fun contactsAreNeverHiddenInSpamButStrangersAre() {
        val s = MessageStore(db) { it == "+919000000001" }
        s.insertAll(listOf("+919000000001", "+919000000002").map { s.buildMsg(raw(it, scamText, 1000), Source.LIVE, null) })
        s.reclassifyAll()
        assertEquals(Category.PERSONAL, s.threadMessages("9000000001").single().category)
        assertEquals(Category.SPAM, s.threadMessages("9000000002").single().category)
        s.setBlocked("9000000001", true) // your own choice still wins
        assertEquals(Category.SPAM, s.threadMessages("9000000001").single().category)
    }

    @Test fun resortKeepsGroupChatsPersonal() {
        val group = raw("+919000000001, +919000000002", "Flat 50% off sale, buy now! $scamText", 1000).copy(threadKey = "g:7", mmsId = 3)
        insert(group)
        store.reclassifyAll()
        assertEquals(Category.PERSONAL, store.threadMessages("g:7").single().category)
    }

    @Test fun importsEmojiWrittenAsSurrogatePairs() {
        val xml = "<smses count='1'><sms address='+919000000001' date='1000' type='1' read='1' body='Hi &#55357;&#56832; there' /></smses>"
        Backup.importStream(store, ByteArrayInputStream(xml.toByteArray()))
        assertEquals("Hi \uD83D\uDE00 there", store.threadMessages("9000000001").single().body)
    }

    @Test fun notificationReplyUsesTheSimThatReceivedTheMessage() {
        insert(
            raw("+919000000001", "on sim one", 1000).copy(subId = 1),
            raw("+919000000001", "on sim two", 2000).copy(subId = 2),
        )
        assertEquals(2, store.lastReceivedSim("9000000001"))
        assertEquals(null, store.lastReceivedSim("9000000002"))
    }

    // ---------- Upcoming (0.10.0) ----------

    private val zone = java.time.ZoneId.systemDefault()
    private fun ms(day: Int, hour: Int) = java.time.LocalDateTime.of(2026, 12, day, hour, 0).atZone(zone).toInstant().toEpochMilli()
    private val ticket = "PNR:2400000001,TRN:12951,DOJ:28-12-26,3A,MMCT-NDLS,DP:17:00,B4 23"
    private val before = java.time.LocalDateTime.of(2026, 12, 21, 9, 0)

    @Test fun upcomingFollowsMessages() {
        val events = org.newsms.organizer.data.EventStore(db)
        insert(raw("VM-DEMOTR-S", ticket, ms(20, 10)))
        assertEquals(1, events.indexNew(ms(21, 9)))
        assertEquals(0, events.indexNew(ms(21, 9)))
        val e = events.upcoming(before).single()
        assertEquals("Train 12951 · MMCT → NDLS", e.title)

        assertEquals(0, events.reminded(e))
        events.setReminded(e, 1)
        assertEquals(1, events.reminded(e))
        assertEquals(0, events.reminded(e.copy(minute = 1100))) // a new time gets its own reminders

        events.setWhen(e.key, e.day + 1, null, ms(21, 9))
        assertTrue(events.upcoming(before).single().let { it.edited && it.day == e.day + 1 && it.minute == null })
        events.setHidden(e.key, true)
        assertTrue(events.upcoming(before).isEmpty())
        assertEquals(1, store.count()) // the SMS stays
        events.setHidden(e.key, false)

        store.setBlocked("DEMOTR", true)
        assertTrue(events.upcoming(before).isEmpty())
        store.setBlocked("DEMOTR", false)
        assertEquals(1, events.upcoming(before).size)
        store.deleteThread("DEMOTR")
        assertTrue(events.upcoming(before).isEmpty())
    }

    @Test fun upgradeFromVersion4KeepsMessages() {
        insert(raw("VM-DEMOTR-S", ticket, ms(20, 10)))
        val d = db.writableDatabase
        d.execSQL("DROP TABLE events"); d.execSQL("DROP TABLE event_user") // as in version 4
        db.onUpgrade(d, 4, LocalDb.VERSION)
        val events = org.newsms.organizer.data.EventStore(db)
        events.indexNew(ms(21, 9))
        assertEquals(1, events.upcoming(before).size)
        assertEquals(1, store.count())
    }

    // ---------- Your year in SMS (0.11.0) ----------

    @Test fun yearInSmsCountsOnlyThatYear() {
        insert(
            raw("VM-HDFCBK-S", "482913 is your OTP. Do not share.", ms(1, 9)),
            raw("AD-DEMOSH-P", "Flat 40% off sale! Shop now", ms(2, 9)), raw("VK-DEMOSH-P", "Last day! 50% off sale", ms(3, 9)),
            raw("AD-OTHER-P", "Big sale! 20% off", ms(3, 10)), raw("+919000000001", "See you at 7", ms(3, 11)),
            raw("+919000000002", scamText, ms(4, 9)), raw("+919000000001", "ok", ms(4, 10), type = SmsType.SENT),
            raw("+919000000001", "last year", ms(1, 9) - 370L * 86_400_000L),
        )
        store.archiveOldOtps(ms(2, 0)) // archived OTPs still count
        val y = store.yearInSms(2026)
        assertEquals(listOf(6, 1, 1, 6, 1, 1), listOf(y.received, y.sent, y.otps, y.otpDigits, y.scams, y.fromPeople))
        assertEquals(java.time.LocalDate.of(2026, 12, 3) to 3, y.busiestDay to y.busiestCount)
        assertEquals("DEMOSH" to 2, org.newsms.organizer.core.Address.threadKey(y.topAdvertiser!!) to y.topAdvertCount)
        assertEquals(1, store.yearInSms(2025).received)
        assertEquals(2025, store.firstYear())
        assertTrue(!y.enough)
        // Nothing that could name a person or company gets into the picture.
        val shared = y.forSharing().toString()
        assertTrue(listOf("DEMOSH", "9000000", "OTHER", "HDFC", "electricity").none { it in shared })
    }

    @Test fun yearInSmsEdges() {
        val empty = store.yearInSms(2026)
        assertEquals(0, empty.received); assertEquals(0, empty.peoplePercent); assertNull(empty.busiestDay); assertNull(store.firstYear())
        fun d(y: Int, m: Int, day: Int) = java.time.LocalDate.of(y, m, day)
        assertEquals(2026, org.newsms.organizer.core.YearInSms.defaultYear(d(2026, 12, 24)))
        assertEquals(2026, org.newsms.organizer.core.YearInSms.defaultYear(d(2027, 1, 5)))
        assertEquals("1,23,456", org.newsms.organizer.core.YearInSms.number(123456))
    }

    // ---------- Battery (0.11.1) ----------

    @Test fun alreadyCopiedMessagesAreNotWorkedOutAgain() {
        val a = raw("+919000000001", "one", ms(1, 9)).copy(systemId = 7)
        val b = raw("+919000000001", "two", ms(1, 10)).copy(systemId = 8)
        insert(a)
        assertEquals(listOf(b), store.notCopied(listOf(a, b)))
        // Android reused the id for a different message: it must still be copied.
        val reused = raw("+919000000002", "three", ms(2, 9)).copy(systemId = 7)
        assertEquals(listOf(reused), store.notCopied(listOf(reused)))
        val noId = raw("+919000000002", "four", ms(2, 10)).copy(systemId = null)
        assertEquals(listOf(noId), store.notCopied(listOf(noId)))
        assertTrue(store.notCopied(emptyList()).isEmpty())
    }

    @Test fun readInTheOtherAppCountsAsReadHere() {
        insert(raw("+919000000001", "one", 1000, systemId = 5, read = false), raw("+919000000001", "two", 2000, systemId = 6, read = false))
        assertEquals(2, store.unreadRefs().size)
        // Same id, different date: another message that reused the id. It must not count.
        assertEquals(0, store.markRead(listOf(org.newsms.organizer.data.PhoneRef(5, 999))))
        assertEquals(1, store.markRead(listOf(org.newsms.organizer.data.PhoneRef(5, 1000))))
        assertEquals(listOf("two"), store.unreadIncoming("9000000001").map { it.body })
    }

    @Test fun messagesStuckSendingBecomeNotSent() {
        insert(raw("+919000000001", "old", 1000, type = SmsType.OUTBOX, systemId = 5), raw("+919000000001", "new", 9000, type = SmsType.OUTBOX, systemId = 6))
        assertEquals(listOf(5L), store.failStuckSending(5000).map { it.systemId })
        assertEquals(listOf(SmsType.FAILED, SmsType.OUTBOX), store.threadMessages("9000000001").map { it.type })
    }

    @Test fun deletingAPictureMessageChecksItsDateToo() {
        val where = org.newsms.organizer.sms.PhoneMms.deleteSelection(listOf(org.newsms.organizer.data.PhoneRef(7, 1733650000000)))
        assertEquals("(_id = 7 AND date IN (1733650000, 1733650000000))", where)
    }

    @Test fun hugeTextInABackupCanBeReadBack() {
        insert(raw("+919000000001", "x".repeat(3_000_000), 1000))
        assertTrue(store.threadMessages("9000000001").single().body.length in 100_000..100_001)
    }

    @Test fun replacedDatabaseIsNoticed() {
        assertTrue(store.isBlank())
        insert(raw("+919000000001", "one", 1000))
        assertEquals(false, store.isBlank())
        store.deleteMessages(store.threadMessages("9000000001").map { it.id })
        assertEquals(false, store.isBlank()) // you deleted them; they must not come back
    }
}
