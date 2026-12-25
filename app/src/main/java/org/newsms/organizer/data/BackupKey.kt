package org.newsms.organizer.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import org.newsms.organizer.core.BackupCrypto
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * The key for password-protected backups.
 *
 * The password itself is never stored. It's turned into a backup key once, and that key is kept wrapped by a
 * key in the phone's secure hardware (Android Keystore), which can't be copied off the phone. This lets weekly
 * backups run without asking. On a new phone, the password is needed to open the backups.
 */
class BackupKey(context: Context) {
    private val sp = context.getSharedPreferences("backup_key", Context.MODE_PRIVATE)

    val isSet: Boolean get() = sp.contains("wrapped")

    fun params(): BackupCrypto.KeyParams? {
        val salt = sp.getString("salt", null) ?: return null
        return BackupCrypto.KeyParams(Base64.decode(salt, Base64.NO_WRAP), sp.getInt("iterations", BackupCrypto.DEFAULT_ITERATIONS))
    }

    /** Sets (or changes) the password. Slow: call off the main thread. */
    fun setPassword(password: CharArray) {
        val params = BackupCrypto.newParams()
        val key = BackupCrypto.deriveKey(password, params)
        try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, wrappingKey())
            val wrapped = c.doFinal(key)
            sp.edit {
                putString("wrapped", Base64.encodeToString(wrapped, Base64.NO_WRAP))
                putString("iv", Base64.encodeToString(c.iv, Base64.NO_WRAP))
                putString("salt", Base64.encodeToString(params.salt, Base64.NO_WRAP))
                putInt("iterations", params.iterations)
            }
        } finally {
            key.fill(0)
        }
    }

    /** The backup key, or null if no password is set or the phone has lost its secure key (it can happen after a system update). */
    fun key(): ByteArray? = runCatching { unwrap() }.getOrNull()

    private fun unwrap(): ByteArray? {
        val wrapped = sp.getString("wrapped", null) ?: return null
        val iv = sp.getString("iv", null) ?: return null
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return c.doFinal(Base64.decode(wrapped, Base64.NO_WRAP))
    }

    fun clear() {
        sp.edit { clear() }
        runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(ALIAS) }
    }

    private fun wrappingKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    companion object {
        private const val ALIAS = "backup_key_wrap"
    }
}
