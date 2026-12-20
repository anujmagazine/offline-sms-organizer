package org.newsms.organizer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.newsms.organizer.core.BackupCrypto
import org.newsms.organizer.core.BackupPasswordException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random

class BackupCryptoTest {
    private val params = BackupCrypto.newParams(iterations = 10_000) // fast for tests; the app uses 310,000
    private val key = BackupCrypto.deriveKey("correct horse".toCharArray(), params)

    private fun seal(plain: ByteArray, k: ByteArray = key): ByteArray {
        val out = ByteArrayOutputStream()
        BackupCrypto.encrypt(out, k, params).use { it.write(plain) }
        return out.toByteArray()
    }

    private fun open(sealed: ByteArray, password: String = "correct horse"): ByteArray {
        val input = ByteArrayInputStream(sealed)
        val header = BackupCrypto.readHeader(input)
        val k = BackupCrypto.deriveKey(password.toCharArray(), header.params)
        return BackupCrypto.decrypt(input, k, header).use { it.readBytes() }
    }

    @Test fun roundTripsAllSizes() {
        for (size in listOf(0, 1, 1000, 65_535, 65_536, 65_537, 3 * 65_536, 300_001)) {
            val plain = Random(size).nextBytes(size)
            val sealed = seal(plain)
            assertTrue(BackupCrypto.isProtected(sealed))
            assertArrayEquals("size $size", plain, open(sealed))
        }
    }

    @Test fun contentIsNotReadableAndEachFileDiffers() {
        val plain = "482913 is your OTP. Rs 500 debited from A/c XX1234".repeat(50).toByteArray()
        val a = seal(plain)
        val b = seal(plain)
        assertFalse(String(a, Charsets.ISO_8859_1).contains("OTP"))
        assertFalse(a.contentEquals(b)) // random nonce per file
    }

    @Test fun wrongPasswordIsRejected() {
        val sealed = seal("hello".toByteArray())
        try { open(sealed, "wrong password"); fail() } catch (e: BackupPasswordException) {
            assertEquals("wrong password or damaged file", e.message)
        }
    }

    @Test fun plainFilesAreRecognised() {
        assertFalse(BackupCrypto.isProtected("<?xml version".toByteArray()))
        try { BackupCrypto.readHeader(ByteArrayInputStream("<?xml version='1.0'?><smses/>".toByteArray())); fail() }
        catch (e: BackupPasswordException) { /* expected */ }
    }

    /** Any truncation, change, dropped or extra data must be detected, never silently accepted. */
    @Test fun tamperingAndTruncationAreDetected() {
        val plain = Random(1).nextBytes(200_000) // 4 chunks
        val sealed = seal(plain)
        fun rejects(bytes: ByteArray, what: String) {
            try {
                val got = open(bytes)
                fail("$what was accepted (${got.size} bytes)")
            } catch (e: BackupPasswordException) { /* expected */ }
        }
        val rnd = Random(2)
        repeat(60) { val n = rnd.nextInt(0, sealed.size); rejects(sealed.copyOf(n), "truncated at $n") }
        repeat(60) {
            val copy = sealed.copyOf(); val i = rnd.nextInt(copy.size)
            copy[i] = (copy[i].toInt() xor (1 shl rnd.nextInt(8))).toByte()
            // A flip in the iteration count can make it unreadable in other ways; still must not succeed.
            try { assertArrayEquals(plain, open(copy)); fail("flipped byte $i accepted") } catch (e: BackupPasswordException) { }
        }
        rejects(sealed + byteArrayOf(0), "extra byte at end")
        // Drop the final chunk: everything still authenticates chunk by chunk, but the end is missing.
        val header = 8 + 1 + 4 + 16 + 7
        val chunkLen = 1 + 4 + 65_536 + 16
        rejects(sealed.copyOf(header + 3 * chunkLen), "missing final chunk")
        // Swap two chunks.
        val swapped = sealed.copyOf()
        sealed.copyInto(swapped, header, header + chunkLen, header + 2 * chunkLen)
        sealed.copyInto(swapped, header + chunkLen, header, header + chunkLen)
        rejects(swapped, "reordered chunks")
    }

    @Test fun chunksCantBeMovedBetweenFiles() {
        val a = seal(Random(3).nextBytes(100_000))
        val b = seal(Random(4).nextBytes(100_000))
        val header = 8 + 1 + 4 + 16 + 7
        val mixed = a.copyOfRange(0, header) + b.copyOfRange(header, b.size)
        try { open(mixed); fail() } catch (e: BackupPasswordException) { }
    }
}
