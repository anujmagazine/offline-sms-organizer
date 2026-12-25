package org.newsms.organizer.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.newsms.organizer.core.Address
import org.newsms.organizer.core.Category
import org.newsms.organizer.core.Classifier
import org.newsms.organizer.core.OtpExtractor
import org.newsms.organizer.core.SenderRule
import org.newsms.organizer.core.YearInSms
import org.newsms.organizer.core.YearRow

/** All reads and writes of the app's own database. Call from a background thread. */
class MessageStore(
    private val helper: LocalDb,
    /** Whether a sender is in the phone's contacts. Their messages are never moved to Spam by scam rules. */
    private val isContact: (String) -> Boolean = { false },
) {

    private val _changes = MutableStateFlow(0L)
    /** Increments after every write so screens can reload. */
    val changes: StateFlow<Long> = _changes

    fun notifyChanged() = _changes.update { it + 1 }

    private val db: SQLiteDatabase get() = helper.writableDatabase

    // ---------- Writing ----------

    fun buildMsg(raw: RawSms, source: Int, rule: SenderRule?): Msg {
        val key = raw.threadKey ?: Address.threadKey(raw.address)
        val incoming = raw.type == SmsType.INBOX
        // One odd message must never stop the ones after it from being copied.
        val result = try { classify(raw.address, raw.body.take(OtpExtractor.MAX_CHECKED), incoming, rule) } catch (e: Exception) { Classifier.Result(Category.PERSONAL, null) }
            catch (e: StackOverflowError) { Classifier.Result(Category.PERSONAL, null) }
        return Msg(
            systemId = raw.systemId,
            address = raw.address,
            threadKey = key,
            // Android can't read back a row of about 2 MB, so a huge text in a backup file would break every list.
            body = if (raw.body.length > MAX_BODY) raw.body.take(MAX_BODY) + "…" else raw.body,
            date = raw.date,
            dateSent = raw.dateSent,
            type = raw.type,
            read = raw.read,
            subId = raw.subId,
            category = result.category,
            otp = result.otp,
            source = source,
            mmsId = raw.mmsId,
            attachments = raw.attachments,
            sender = raw.sender,
        )
    }

    private fun classify(address: String, body: String, incoming: Boolean, rule: SenderRule?): Classifier.Result {
        if (Attachments.isGroupAddress(address) && rule?.blocked != true)
            return Classifier.Result(rule?.category ?: Category.PERSONAL, null) // group chats are people
        val r = Classifier.classify(address, body, incoming, rule)
        // Someone you saved as a contact still gets the warning, but their message isn't hidden in Spam.
        return if (r.category == Category.SPAM && rule?.blocked != true && rule?.category != Category.SPAM && isContact(address))
            Classifier.Result(Category.PERSONAL, null) else r
    }

    /** Of [batch], the messages not copied from the phone yet (same id and same date means the same message). */
    fun notCopied(batch: List<RawSms>): List<RawSms> {
        if (batch.isEmpty()) return batch
        val known = HashSet<Pair<Long, Long>>()
        for (chunk in batch.mapNotNull { it.systemId }.chunked(500)) {
            db.rawQuery("SELECT system_id, date FROM messages WHERE mms_id IS NULL AND system_id IN (${chunk.joinToString(",")})", null)
                .use { c -> while (c.moveToNext()) known += c.getLong(0) to c.getLong(1) }
        }
        return batch.filter { it.systemId == null || (it.systemId to it.date) !in known }
    }

    /** Inserts messages, skipping duplicates and messages you deleted earlier. Never changes existing messages' content. */
    fun insertAll(msgs: List<Msg>): InsertResult {
        if (msgs.isEmpty()) return InsertResult.EMPTY
        var inserted = 0
        var duplicates = 0
        var deleted = 0
        val d = db
        d.beginTransaction()
        try {
            val insert = d.compileStatement(
                "INSERT OR IGNORE INTO messages(system_id, address, thread_key, body, date, date_sent, type, read, " +
                    "sub_id, category, otp, source, dedup_key, mms_id, attachments, sender) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)"
            )
            val isDeleted = d.compileStatement("SELECT COUNT(*) FROM deleted_keys WHERE dedup_key = ?")
            val backfill = d.compileStatement(
                "UPDATE messages SET system_id = ? WHERE dedup_key = ? AND system_id IS NULL"
            )
            for (m in msgs) {
                val key = dedupKey(m)
                isDeleted.bindString(1, key)
                if (isDeleted.simpleQueryForLong() > 0) {
                    deleted++
                    continue
                }
                insert.clearBindings()
                if (m.systemId != null) insert.bindLong(1, m.systemId) else insert.bindNull(1)
                insert.bindString(2, m.address)
                insert.bindString(3, m.threadKey)
                insert.bindString(4, m.body)
                insert.bindLong(5, m.date)
                insert.bindLong(6, m.dateSent)
                insert.bindLong(7, m.type.toLong())
                insert.bindLong(8, if (m.read) 1 else 0)
                insert.bindLong(9, m.subId.toLong())
                insert.bindString(10, m.category.name)
                if (m.otp != null) insert.bindString(11, m.otp) else insert.bindNull(11)
                insert.bindLong(12, m.source.toLong())
                insert.bindString(13, key)
                if (m.mmsId != null) insert.bindLong(14, m.mmsId) else insert.bindNull(14)
                if (m.attachments != null) insert.bindString(15, m.attachments) else insert.bindNull(15)
                if (m.sender != null) insert.bindString(16, m.sender) else insert.bindNull(16)
                if (insert.executeInsert() == -1L) {
                    duplicates++
                    if (m.systemId != null) {
                        backfill.bindLong(1, m.systemId)
                        backfill.bindString(2, key)
                        backfill.executeUpdateDelete()
                    }
                } else {
                    inserted++
                }
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
        return InsertResult(inserted, duplicates, deleted)
    }

    /** Inserts one message and returns its id (the existing id if it was a duplicate), or -1 if you deleted it before. */
    fun insertOne(m: Msg): Long {
        insertAll(listOf(m))
        return idForKey(dedupKey(m)) ?: -1L
    }

    fun idForKey(key: String): Long? =
        db.rawQuery("SELECT id FROM messages WHERE dedup_key = ?", arrayOf(key)).use { c ->
            if (c.moveToFirst()) c.getLong(0) else null
        }

    fun dedupKey(m: Msg): String =
        Address.dedupKey(m.threadKey, m.date, m.incoming, if (m.mmsId != null) "mms:${m.mmsId}:${m.body}" else m.body)

    fun messageByMmsId(mmsId: Long): Msg? =
        db.rawQuery("SELECT * FROM messages WHERE mms_id = ?", arrayOf(mmsId.toString())).use { c ->
            if (c.moveToFirst()) c.toMsg() else null
        }

    /** Phone MMS ids of unread incoming picture messages in a conversation. */
    fun unreadMmsIds(threadKey: String): List<Long> =
        db.rawQuery(
            "SELECT mms_id FROM messages WHERE thread_key = ? AND read = 0 AND type = 1 AND mms_id IS NOT NULL",
            arrayOf(threadKey)
        ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }

    fun mmsRefsFor(ids: List<Long>): List<PhoneRef> = ids.chunked(500).flatMap { chunk ->
        db.rawQuery("SELECT mms_id, date FROM messages WHERE mms_id IS NOT NULL AND id IN (${chunk.joinToString(",")})", null)
            .use { c -> buildList { while (c.moveToNext()) add(PhoneRef(c.getLong(0), c.getLong(1))) } }
    }

    fun mmsRefsForThread(threadKey: String): List<PhoneRef> =
        db.rawQuery("SELECT mms_id, date FROM messages WHERE mms_id IS NOT NULL AND archived != 1 AND thread_key = ?", arrayOf(threadKey))
            .use { c -> buildList { while (c.moveToNext()) add(PhoneRef(c.getLong(0), c.getLong(1))) } }

    // ---------- Picture messages waiting to download ----------

    fun pendingMms(location: String): MmsPending? =
        db.rawQuery("SELECT location, tx_id, sender, sub_id, received, attempts, state FROM mms_pending WHERE location = ?", arrayOf(location))
            .use { c -> if (c.moveToFirst()) MmsPending(c.getString(0), c.getString(1), c.getString(2), c.getInt(3), c.getLong(4), c.getInt(5), c.getInt(6)) else null }

    fun savePendingMms(p: MmsPending) {
        db.insertWithOnConflict("mms_pending", null, ContentValues().apply {
            put("location", p.location); put("tx_id", p.txId); put("sender", p.sender); put("sub_id", p.subId)
            put("received", p.received); put("attempts", p.attempts); put("state", p.state)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun updatePendingMms(location: String, attempts: Int, state: Int) {
        db.update("mms_pending", ContentValues().apply { put("attempts", attempts); put("state", state) }, "location = ?", arrayOf(location))
    }

    /** Downloads worth trying again: failed, or stuck for more than 10 minutes; at most 5 tries, within 7 days. */
    fun retryableMms(now: Long = System.currentTimeMillis()): List<MmsPending> =
        db.rawQuery(
            "SELECT location, tx_id, sender, sub_id, received, attempts, state FROM mms_pending WHERE attempts < 5 AND received > ? AND " +
                "(state IN (${MmsPending.WAITING}, ${MmsPending.FAILED}) OR (state = ${MmsPending.DOWNLOADING} AND received < ?))",
            arrayOf((now - 7 * 86_400_000L).toString(), (now - 10 * 60_000L).toString())
        ).use { c -> buildList { while (c.moveToNext()) add(MmsPending(c.getString(0), c.getString(1), c.getString(2), c.getInt(3), c.getLong(4), c.getInt(5), c.getInt(6))) } }

    /** SMS only: picture messages aren't written to XML backups (they stay in the phone's MMS storage). */
    fun smsCount(): Int =
        db.rawQuery("SELECT COUNT(*) FROM messages WHERE mms_id IS NULL", null).use { c -> c.moveToFirst(); c.getInt(0) }

    fun updateType(id: Long, type: Int) {
        db.update("messages", ContentValues().apply { put("type", type) }, "id = ?", arrayOf(id.toString()))
    }

    /**
     * Messages still "Sending…" since before [before]: the phone was restarted, or never reported back. Marks them
     * as not sent, so they can be retried. Returns their phone-database ids.
     */
    fun failStuckSending(before: Long): List<PhoneRef> {
        val where = "type IN (${SmsType.OUTBOX}, ${SmsType.QUEUED}) AND date < ?"
        val args = arrayOf(before.toString())
        val refs = db.rawQuery("SELECT system_id, date FROM messages WHERE system_id IS NOT NULL AND $where", args)
            .use { c -> buildList { while (c.moveToNext()) add(PhoneRef(c.getLong(0), c.getLong(1))) } }
        if (db.update("messages", ContentValues().apply { put("type", SmsType.FAILED) }, where, args) > 0) notifyChanged()
        return refs
    }

    fun updateSystemId(id: Long, systemId: Long) {
        db.update("messages", ContentValues().apply { put("system_id", systemId) }, "id = ?", arrayOf(id.toString()))
    }

    /** Marks a conversation read. Returns the phone-database ids of the messages that changed. */
    fun markThreadRead(threadKey: String): List<Long> {
        val systemIds = db.rawQuery(
            "SELECT system_id FROM messages WHERE thread_key = ? AND read = 0 AND type = 1 AND system_id IS NOT NULL",
            arrayOf(threadKey)
        ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
        db.update(
            "messages", ContentValues().apply { put("read", 1) },
            "thread_key = ? AND read = 0", arrayOf(threadKey)
        )
        return systemIds
    }

    /** Deletes messages from this app. Returns where to find them in the phone's database. */
    fun deleteMessages(ids: List<Long>): List<PhoneRef> {
        if (ids.isEmpty()) return emptyList()
        val refs = mutableListOf<PhoneRef>()
        val d = db
        d.beginTransaction()
        try {
            for (chunk in ids.chunked(500)) {
                val inList = chunk.joinToString(",")
                d.rawQuery("SELECT dedup_key, system_id, date FROM messages WHERE id IN ($inList)", null).use { c ->
                    while (c.moveToNext()) {
                        d.execSQL("INSERT OR IGNORE INTO deleted_keys(dedup_key) VALUES (?)", arrayOf(c.getString(0)))
                        if (!c.isNull(1)) refs += PhoneRef(c.getLong(1), c.getLong(2))
                    }
                }
                d.execSQL("DELETE FROM messages WHERE id IN ($inList)")
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
        return refs
    }

    /** Deletes the messages shown in a conversation. Archived OTPs aren't shown there, so they're kept. */
    fun deleteThread(threadKey: String): List<PhoneRef> {
        val ids = db.rawQuery("SELECT id FROM messages WHERE thread_key = ? AND archived != 1", arrayOf(threadKey)).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }
        return deleteMessages(ids)
    }

    // ---------- Sender rules ----------

    fun rule(threadKey: String): SenderRule? =
        db.rawQuery("SELECT category, blocked FROM sender_rules WHERE thread_key = ?", arrayOf(threadKey)).use { c ->
            if (c.moveToFirst()) SenderRule(threadKey, Category.fromName(c.getString(0)), c.getInt(1) == 1) else null
        }

    fun rules(): Map<String, SenderRule> =
        db.rawQuery("SELECT thread_key, category, blocked FROM sender_rules", null).use { c ->
            buildMap {
                while (c.moveToNext()) {
                    val k = c.getString(0)
                    put(k, SenderRule(k, Category.fromName(c.getString(1)), c.getInt(2) == 1))
                }
            }
        }

    fun blockedSenders(): List<String> =
        db.rawQuery("SELECT thread_key FROM sender_rules WHERE blocked = 1 ORDER BY thread_key", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }

    private fun saveRule(rule: SenderRule) {
        db.insertWithOnConflict(
            "sender_rules", null,
            ContentValues().apply {
                put("thread_key", rule.threadKey)
                put("category", rule.category?.name)
                put("blocked", if (rule.blocked) 1 else 0)
            },
            SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /** Puts all messages of this sender (except OTPs) in a category, now and in future. */
    fun setThreadCategory(threadKey: String, category: Category) {
        val old = rule(threadKey)
        saveRule(SenderRule(threadKey, category, old?.blocked ?: false))
        reclassifyThread(threadKey)
    }

    fun setBlocked(threadKey: String, blocked: Boolean) {
        val old = rule(threadKey)
        saveRule(SenderRule(threadKey, old?.category, blocked))
        reclassifyThread(threadKey)
    }

    private fun reclassifyThread(threadKey: String) {
        val rule = rule(threadKey)
        val msgs = threadMessages(threadKey)
        updateCategories(msgs.map { it to classify(it.address, it.body, it.incoming, rule) })
    }

    /** Re-runs categorization on every message (keeps your sender choices). Returns how many changed. */
    fun reclassifyAll(progress: (Int, Int) -> Unit = { _, _ -> }): Int {
        val rules = rules()
        val total = count()
        var done = 0
        var changed = 0
        var lastId = 0L
        while (true) {
            val batch = db.rawQuery(
                "SELECT * FROM messages WHERE id > ? ORDER BY id LIMIT 1000", arrayOf(lastId.toString())
            ).use { c -> buildList { while (c.moveToNext()) add(c.toMsg()) } }
            if (batch.isEmpty()) break
            lastId = batch.last().id
            changed += updateCategories(batch.map {
                it to classify(it.address, it.body, it.incoming, rules[it.threadKey])
            })
            done += batch.size
            progress(done, total)
        }
        return changed
    }

    private fun updateCategories(items: List<Pair<Msg, Classifier.Result>>): Int {
        var changed = 0
        val d = db
        d.beginTransaction()
        try {
            val st = d.compileStatement("UPDATE messages SET category = ?, otp = ? WHERE id = ?")
            for ((m, r) in items) {
                if (m.category == r.category && m.otp == r.otp) continue
                st.clearBindings()
                st.bindString(1, r.category.name)
                if (r.otp != null) st.bindString(2, r.otp) else st.bindNull(2)
                st.bindLong(3, m.id)
                st.executeUpdateDelete()
                changed++
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
        return changed
    }

    // ---------- Reading ----------

    /** Conversations, newest first. [filter] null = all except spam. */
    fun conversations(filter: Category?): List<Conversation> {
        val where = (if (filter == null) "category != 'SPAM'" else "category = ?") + " AND archived != 1"
        val args = if (filter == null) null else arrayOf(filter.name)
        return db.rawQuery(
            "SELECT thread_key, address, body, MAX(date) AS d, type, category, otp, " +
                "SUM(CASE WHEN read = 0 AND type = 1 THEN 1 ELSE 0 END) AS unread, COUNT(*) AS cnt, attachments " +
                "FROM messages WHERE $where GROUP BY thread_key ORDER BY d DESC",
            args
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(
                        Conversation(
                            threadKey = c.getString(0),
                            address = c.getString(1),
                            snippet = c.getString(2),
                            date = c.getLong(3),
                            type = c.getInt(4),
                            category = Category.fromName(c.getString(5)) ?: Category.PERSONAL,
                            otp = c.getString(6),
                            unread = c.getInt(7),
                            count = c.getInt(8),
                            attachments = c.getString(9),
                        )
                    )
                }
            }
        }
    }

    /** Unread incoming messages per category; key null = all except spam. */
    fun unreadCounts(): Map<Category?, Int> {
        val map = HashMap<Category?, Int>()
        db.rawQuery(
            "SELECT category, COUNT(*) FROM messages WHERE read = 0 AND type = 1 AND archived != 1 GROUP BY category", null
        ).use { c ->
            while (c.moveToNext()) {
                val cat = Category.fromName(c.getString(0)) ?: continue
                map[cat] = c.getInt(1)
            }
        }
        map[null] = map.filterKeys { it != null && it != Category.SPAM }.values.sum()
        return map
    }

    /** SIM that received the newest message in a conversation, or null if unknown. */
    fun lastReceivedSim(threadKey: String): Int? =
        threadMessages(threadKey).filter { it.type == SmsType.INBOX && it.subId >= 0 }.maxByOrNull { it.date }?.subId

    fun threadMessages(threadKey: String): List<Msg> =
        db.rawQuery("SELECT * FROM messages WHERE thread_key = ? AND archived != 1 ORDER BY date ASC, id ASC", arrayOf(threadKey))
            .use { c -> buildList { while (c.moveToNext()) add(c.toMsg()) } }

    /** Nothing copied and nothing deleted: a new or replaced database, so everything on the phone needs copying. */
    fun isBlank(): Boolean =
        db.rawQuery("SELECT EXISTS(SELECT 1 FROM messages) + EXISTS(SELECT 1 FROM deleted_keys)", null).use { c -> c.moveToFirst(); c.getInt(0) == 0 }

    fun maxId(): Long = db.rawQuery("SELECT IFNULL(MAX(id), 0) FROM messages", null).use { c -> c.moveToFirst(); c.getLong(0) }

    /** Conversations that got new unread incoming messages (not spam) with local id > [afterId] and date >= [since]. */
    fun newUnreadThreads(afterId: Long, since: Long): List<String> =
        db.rawQuery(
            "SELECT thread_key FROM messages WHERE id > ? AND type = 1 AND read = 0 AND category != ? AND date >= ? " +
                "GROUP BY thread_key ORDER BY MAX(date) ASC",
            arrayOf(afterId.toString(), Category.SPAM.name, since.toString())
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    /** Phone-database ids of unread incoming messages in a conversation. */
    fun unreadSystemIds(threadKey: String): List<Long> =
        db.rawQuery(
            "SELECT system_id FROM messages WHERE thread_key = ? AND read = 0 AND type = 1 AND system_id IS NOT NULL",
            arrayOf(threadKey)
        ).use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }

    /** The newest unread incoming SMS that also exist on the phone. */
    fun unreadRefs(limit: Int = 3000): List<PhoneRef> =
        db.rawQuery(
            "SELECT system_id, date FROM messages WHERE read = 0 AND type = 1 AND system_id IS NOT NULL ORDER BY date DESC LIMIT $limit", null
        ).use { c -> buildList { while (c.moveToNext()) add(PhoneRef(c.getLong(0), c.getLong(1))) } }

    /** Marks single messages read, in this app only. Returns how many changed. */
    fun markRead(refs: List<PhoneRef>): Int = refs.chunked(100).sumOf { chunk ->
        db.update(
            "messages", ContentValues().apply { put("read", 1) },
            "read = 0 AND (" + chunk.joinToString(" OR ") { "(system_id = ${it.systemId} AND date = ${it.date})" } + ")", null
        )
    }

    fun unreadIncoming(threadKey: String, limit: Int = 6): List<Msg> =
        db.rawQuery(
            "SELECT * FROM messages WHERE thread_key = ? AND read = 0 AND type = 1 AND archived != 1 ORDER BY date DESC LIMIT $limit",
            arrayOf(threadKey)
        ).use { c -> buildList { while (c.moveToNext()) add(c.toMsg()) }.reversed() }

    fun message(id: Long): Msg? =
        db.rawQuery("SELECT * FROM messages WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) c.toMsg() else null
        }

    /** Full-text search. Every word must match (word beginnings count: "hdf" finds "HDFC"). */
    fun search(query: String, limit: Int = 300): List<Msg> {
        val tokens = searchWords(query)
        if (tokens.isEmpty()) return emptyList()
        // The word index can't find "500" inside "₹500" and doesn't suit Indian scripts, so look through the text itself.
        if (tokens.any { t -> t.any { it.isDigit() || it.code > 127 } }) {
            val where = tokens.joinToString(" AND ") { "(body LIKE ? OR address LIKE ?)" }
            return db.rawQuery(
                "SELECT * FROM messages WHERE $where AND archived != 1 ORDER BY date DESC LIMIT $limit",
                tokens.flatMap { listOf("%$it%", "%$it%") }.toTypedArray()
            ).use { c -> buildList { while (c.moveToNext()) add(c.toMsg()) } }
        }
        val match = tokens.joinToString(" ") { "$it*" }
        return db.rawQuery(
            "SELECT m.* FROM messages m JOIN messages_fts f ON f.docid = m.id " +
                "WHERE messages_fts MATCH ? AND m.archived != 1 ORDER BY m.date DESC LIMIT $limit",
            arrayOf(match)
        ).use { c -> buildList { while (c.moveToNext()) add(c.toMsg()) } }
    }

    // ---------- Archive (OTPs only; never deletes) ----------

    private val archivable = "category = '${Category.OTP.name}' AND archived = 0 AND date < ?"

    /** How many OTP messages older than [before] (epoch millis) would be archived. */
    fun countArchivableOtps(before: Long): Int =
        db.rawQuery("SELECT COUNT(*) FROM messages WHERE $archivable", arrayOf(before.toString()))
            .use { c -> c.moveToFirst(); c.getInt(0) }

    /** Archives OTP messages older than [before]. Messages you restored earlier are left alone. Returns how many. */
    fun archiveOldOtps(before: Long): Int =
        db.update("messages", ContentValues().apply { put("archived", 1) }, archivable, arrayOf(before.toString()))

    fun archivedCount(): Int =
        db.rawQuery("SELECT COUNT(*) FROM messages WHERE archived = 1", null).use { c -> c.moveToFirst(); c.getInt(0) }

    fun archivedMessages(limit: Int = 1000): List<Msg> =
        db.rawQuery("SELECT * FROM messages WHERE archived = 1 ORDER BY date DESC LIMIT $limit", null)
            .use { c -> buildList { while (c.moveToNext()) add(c.toMsg()) } }

    /** Brings messages back. They won't be archived automatically again. */
    fun restore(ids: List<Long>) {
        for (chunk in ids.chunked(500)) {
            db.execSQL("UPDATE messages SET archived = 2 WHERE archived = 1 AND id IN (${chunk.joinToString(",")})")
        }
    }

    fun restoreAll(): Int =
        db.update("messages", ContentValues().apply { put("archived", 2) }, "archived = 1", null)

    fun count(): Int = db.rawQuery("SELECT COUNT(*) FROM messages", null).use { c -> c.moveToFirst(); c.getInt(0) }

    /** Phone-database ids of messages already in this app. */
    fun systemIds(): Set<Long> =
        db.rawQuery("SELECT system_id FROM messages WHERE system_id IS NOT NULL", null)
            .use { c -> buildSet { while (c.moveToNext()) add(c.getLong(0)) } }

    /** Year of the oldest message, or null if there are none. */
    fun firstYear(): Int? = db.rawQuery("SELECT MIN(date) FROM messages WHERE date > 0", null).use { c ->
        if (c.moveToFirst() && !c.isNull(0)) java.time.Instant.ofEpochMilli(c.getLong(0)).atZone(java.time.ZoneId.systemDefault()).year else null
    }

    /** The hidden yearly summary. Includes archived OTPs; messages you deleted aren't counted. */
    fun yearInSms(year: Int): YearInSms {
        val r = YearInSms.range(year, java.time.ZoneId.systemDefault())
        return db.rawQuery(
            "SELECT thread_key, address, body, date, type, category, otp FROM messages WHERE date BETWEEN ? AND ?",
            arrayOf(r.first.toString(), r.last.toString())
        ).use { c ->
            YearInSms.compute(year, generateSequence { if (c.moveToNext()) c else null }.map {
                YearRow(
                    it.getString(0), it.getString(1), it.getString(2), it.getLong(3), it.getInt(4) == SmsType.INBOX,
                    Category.fromName(it.getString(5)) ?: Category.PERSONAL, it.getString(6),
                )
            })
        }
    }

    fun counts(): StoreCounts = db.rawQuery(
        "SELECT COUNT(*), " +
            "SUM(CASE WHEN system_id IS NOT NULL THEN 1 ELSE 0 END), " +
            "SUM(CASE WHEN source = ${Source.BACKUP_FILE} THEN 1 ELSE 0 END), " +
            "SUM(CASE WHEN source = ${Source.LIVE} THEN 1 ELSE 0 END) FROM messages",
        null
    ).use { c ->
        c.moveToFirst()
        StoreCounts(c.getInt(0), c.getInt(1), c.getInt(2), c.getInt(3))
    }

    /** Streams every message, oldest first, without loading them all into memory. */
    fun forEachMessage(block: (Msg) -> Unit) {
        var lastId = 0L
        while (true) {
            val batch = db.rawQuery(
                "SELECT * FROM messages WHERE id > ? ORDER BY id LIMIT 1000", arrayOf(lastId.toString())
            ).use { c -> buildList { while (c.moveToNext()) add(c.toMsg()) } }
            if (batch.isEmpty()) return
            batch.forEach(block)
            lastId = batch.last().id
        }
    }

    companion object {
        private const val MAX_BODY = 100_000

        /** Search words: runs of letters (with the vowel signs of Indian scripts) and digits. */
        fun searchWords(query: String): List<String> =
            query.lowercase().split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotBlank() }
    }

    private fun Cursor.toMsg(): Msg {
        val sys = getColumnIndexOrThrow("system_id")
        return Msg(
            id = getLong(getColumnIndexOrThrow("id")),
            systemId = if (isNull(sys)) null else getLong(sys),
            address = getString(getColumnIndexOrThrow("address")),
            threadKey = getString(getColumnIndexOrThrow("thread_key")),
            body = getString(getColumnIndexOrThrow("body")),
            date = getLong(getColumnIndexOrThrow("date")),
            dateSent = getLong(getColumnIndexOrThrow("date_sent")),
            type = getInt(getColumnIndexOrThrow("type")),
            read = getInt(getColumnIndexOrThrow("read")) == 1,
            subId = getInt(getColumnIndexOrThrow("sub_id")),
            category = Category.fromName(getString(getColumnIndexOrThrow("category"))) ?: Category.PERSONAL,
            otp = getString(getColumnIndexOrThrow("otp")),
            source = getInt(getColumnIndexOrThrow("source")),
            mmsId = getColumnIndex("mms_id").let { if (it < 0 || isNull(it)) null else getLong(it) },
            attachments = getColumnIndex("attachments").let { if (it < 0) null else getString(it) },
            sender = getColumnIndex("sender").let { if (it < 0) null else getString(it) },
        )
    }
}
