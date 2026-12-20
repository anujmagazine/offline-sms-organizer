package org.newsms.organizer.core

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.FilterOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Wrong password, or a damaged/incomplete protected backup (these can't be told apart, by design). */
class BackupPasswordException(message: String) : Exception(message)

/**
 * Password-protected backup files.
 *
 * Format (all integers big-endian):
 *   "OSMSBAK1"  magic, 8 bytes
 *   kdf         1 byte  (1 = PBKDF2-HMAC-SHA256)
 *   iterations  4 bytes
 *   salt        16 bytes
 *   nonce       7 bytes (random per file)
 *   chunks...   each: final flag (1 byte) + length (4 bytes) + AES-256-GCM ciphertext with tag
 *
 * Each chunk holds up to 64 KB of plaintext. Its GCM nonce is the file nonce + chunk counter + final flag,
 * and the header is authenticated with every chunk, so chunks can't be reordered, dropped, swapped between
 * files or cut off without detection. The plaintext is the gzipped backup XML.
 */
object BackupCrypto {
    private val MAGIC = "OSMSBAK1".toByteArray(Charsets.US_ASCII)
    private const val KDF_PBKDF2_SHA256 = 1
    const val DEFAULT_ITERATIONS = 310_000
    private const val SALT_LEN = 16
    private const val NONCE_PREFIX_LEN = 7
    private const val CHUNK = 64 * 1024
    private const val TAG_BITS = 128
    private val HEADER_LEN = MAGIC.size + 1 + 4 + SALT_LEN + NONCE_PREFIX_LEN
    const val MIN_PASSWORD_LENGTH = 8

    data class KeyParams(val salt: ByteArray, val iterations: Int)

    class Header(val params: KeyParams, val noncePrefix: ByteArray, val bytes: ByteArray)

    private val random = SecureRandom()

    fun newParams(iterations: Int = DEFAULT_ITERATIONS) = KeyParams(ByteArray(SALT_LEN).also { random.nextBytes(it) }, iterations)

    /** Turns a password into a 256-bit key. Deliberately slow (about a second on a phone). */
    fun deriveKey(password: CharArray, params: KeyParams): ByteArray {
        val spec = PBEKeySpec(password, params.salt, params.iterations, 256)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** True if [start] (the first bytes of a file) is a protected backup. */
    fun isProtected(start: ByteArray): Boolean = start.size >= MAGIC.size && MAGIC.indices.all { start[it] == MAGIC[it] }

    /** Wraps [out]: everything written is encrypted. Closing writes the final chunk and closes [out]. */
    fun encrypt(out: OutputStream, key: ByteArray, params: KeyParams): OutputStream {
        val nonce = ByteArray(NONCE_PREFIX_LEN).also { random.nextBytes(it) }
        val header = ByteArrayOutputStream().apply {
            write(MAGIC); write(KDF_PBKDF2_SHA256); writeInt(params.iterations); write(params.salt); write(nonce)
        }.toByteArray()
        out.write(header)
        return Encryptor(out, SecretKeySpec(key, "AES"), nonce, header)
    }

    fun readHeader(input: InputStream): Header {
        val bytes = ByteArray(HEADER_LEN)
        try { DataInputStream(input).readFully(bytes) } catch (e: EOFException) { throw BackupPasswordException("not a protected backup") }
        if (!isProtected(bytes)) throw BackupPasswordException("not a protected backup")
        if (bytes[MAGIC.size].toInt() != KDF_PBKDF2_SHA256) throw BackupPasswordException("unsupported backup format")
        var p = MAGIC.size + 1
        val iterations = ((bytes[p].toInt() and 0xFF) shl 24) or ((bytes[p + 1].toInt() and 0xFF) shl 16) or
            ((bytes[p + 2].toInt() and 0xFF) shl 8) or (bytes[p + 3].toInt() and 0xFF)
        p += 4
        if (iterations < 10_000 || iterations > 10_000_000) throw BackupPasswordException("unsupported backup format")
        val salt = bytes.copyOfRange(p, p + SALT_LEN); p += SALT_LEN
        val nonce = bytes.copyOfRange(p, p + NONCE_PREFIX_LEN)
        return Header(KeyParams(salt, iterations), nonce, bytes)
    }

    /** Decrypting stream over the rest of [input], after [readHeader]. Throws BackupPasswordException on a wrong key or damage. */
    fun decrypt(input: InputStream, key: ByteArray, header: Header): InputStream =
        Decryptor(DataInputStream(input), SecretKeySpec(key, "AES"), header.noncePrefix, header.bytes)

    private fun nonce(prefix: ByteArray, counter: Int, final: Boolean) = ByteArray(12).also {
        prefix.copyInto(it)
        it[7] = (counter ushr 24).toByte(); it[8] = (counter ushr 16).toByte(); it[9] = (counter ushr 8).toByte(); it[10] = counter.toByte()
        it[11] = if (final) 1 else 0
    }

    private fun ByteArrayOutputStream.writeInt(v: Int) { write(v ushr 24); write(v ushr 16); write(v ushr 8); write(v) }

    private class Encryptor(out: OutputStream, val key: SecretKeySpec, val prefix: ByteArray, val aad: ByteArray) : FilterOutputStream(out) {
        private val buf = ByteArray(CHUNK)
        private var len = 0
        private var counter = 0
        private var closed = false

        override fun write(b: Int) {
            if (len == CHUNK) flushChunk(false)
            buf[len++] = b.toByte()
        }

        override fun write(b: ByteArray, off: Int, n: Int) {
            var o = off
            var left = n
            while (left > 0) {
                if (len == CHUNK) flushChunk(false)
                val take = minOf(left, CHUNK - len)
                System.arraycopy(b, o, buf, len, take)
                len += take; o += take; left -= take
            }
        }

        private fun flushChunk(final: Boolean) {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, counter, final)))
            c.updateAAD(aad)
            val ct = c.doFinal(buf, 0, len)
            out.write(if (final) 1 else 0)
            out.write(ct.size ushr 24); out.write(ct.size ushr 16); out.write(ct.size ushr 8); out.write(ct.size)
            out.write(ct)
            if (counter == Int.MAX_VALUE) throw GeneralSecurityException("backup too large")
            counter++
            len = 0
        }

        override fun flush() = out.flush()

        override fun close() {
            if (closed) return
            closed = true
            try { flushChunk(true); out.flush() } finally { out.close() }
        }
    }

    private class Decryptor(val input: DataInputStream, val key: SecretKeySpec, val prefix: ByteArray, val aad: ByteArray) : InputStream() {
        private var buf = ByteArray(0)
        private var pos = 0
        private var counter = 0
        private var done = false

        private fun fill(): Boolean {
            while (pos >= buf.size) {
                if (done) return false
                val flag: Int
                val len: Int
                try {
                    flag = input.readUnsignedByte()
                    len = input.readInt()
                } catch (e: EOFException) {
                    throw BackupPasswordException("the backup is incomplete")
                }
                if (flag > 1 || len < 16 || len > CHUNK + 16) throw BackupPasswordException("the backup is damaged")
                val ct = ByteArray(len)
                try { input.readFully(ct) } catch (e: EOFException) { throw BackupPasswordException("the backup is incomplete") }
                val final = flag == 1
                buf = try {
                    Cipher.getInstance("AES/GCM/NoPadding").run {
                        init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, counter, final)))
                        updateAAD(aad)
                        doFinal(ct)
                    }
                } catch (e: GeneralSecurityException) {
                    throw BackupPasswordException(if (counter == 0) "wrong password or damaged file" else "the backup is damaged")
                }
                pos = 0
                counter++
                if (final) {
                    done = true
                    if (input.read() != -1) throw BackupPasswordException("the backup is damaged")
                }
            }
            return true
        }

        override fun read(): Int = if (fill()) buf[pos++].toInt() and 0xFF else -1

        override fun read(b: ByteArray, off: Int, n: Int): Int {
            if (n == 0) return 0
            if (!fill()) return -1
            val take = minOf(n, buf.size - pos)
            System.arraycopy(buf, pos, b, off, take)
            pos += take
            return take
        }

        override fun close() = input.close()
    }
}
