package fit.daft.app.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Hardware-backed Android Keystore AES-256-GCM vault for OAuth tokens and Nostr private keys,
 * plus portable AES-256-GCM payload encryption for encrypted DAFT.fit backups.
 */
class KeystoreVault(context: Context) {
    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "daft_fit_vault_aes256_v1"
        private const val PREFS_NAME = "daft_fit_secure_vault"
        private const val GCM_IV_LEN = 12
        private const val GCM_TAG_BITS = 128

        const val KEY_STRAVA_CLIENT_ID = "strava_client_id"
        const val KEY_STRAVA_CLIENT_SECRET = "strava_client_secret"
        const val KEY_STRAVA_ACCESS = "strava_access_token"
        const val KEY_STRAVA_REFRESH = "strava_refresh_token"
        const val KEY_STRAVA_EXPIRES_AT = "strava_expires_at"
        const val KEY_STRAVA_ATHLETE = "strava_athlete_name"

        const val KEY_INTERVALS_CLIENT_ID = "intervals_client_id"
        const val KEY_INTERVALS_CLIENT_SECRET = "intervals_client_secret"
        const val KEY_INTERVALS_ACCESS = "intervals_access_token"
        const val KEY_INTERVALS_ATHLETE_ID = "intervals_athlete_id"
        const val KEY_INTERVALS_ATHLETE_NAME = "intervals_athlete_name"

        const val KEY_NOSTR_PRIVKEY_HEX = "nostr_privkey_hex"
        const val KEY_NOSTR_PUBKEY_HEX = "nostr_pubkey_hex"

        const val KEY_GARMIN_CLIENT_ID = "garmin_client_id"
        const val KEY_GARMIN_CLIENT_SECRET = "garmin_client_secret"
        const val KEY_GARMIN_ACCESS = "garmin_access_token"
        const val KEY_GARMIN_REFRESH = "garmin_refresh_token"
        const val KEY_GARMIN_EXPIRES_AT = "garmin_expires_at"
        const val KEY_GARMIN_USER_NAME = "garmin_user_name"

        private val secureRandom = SecureRandom()

        fun encryptWithRawKey(plaintext: ByteArray, key32: ByteArray): ByteArray {
            require(key32.size == 32) { "AES-256 key must be 32 bytes" }
            val iv = ByteArray(GCM_IV_LEN).also { secureRandom.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            val ciphertext = cipher.doFinal(plaintext)
            return iv + ciphertext
        }

        fun decryptWithRawKey(blob: ByteArray, key32: ByteArray): ByteArray {
            require(key32.size == 32) { "AES-256 key must be 32 bytes" }
            require(blob.size > GCM_IV_LEN + 16) { "Encrypted payload too short" }
            val iv = blob.copyOfRange(0, GCM_IV_LEN)
            val ciphertext = blob.copyOfRange(GCM_IV_LEN, blob.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key32, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            return cipher.doFinal(ciphertext)
        }

        fun deriveBackupKeyFromSecret(secretBytes: ByteArray): ByteArray {
            val md = MessageDigest.getInstance("SHA-256")
            md.update("daft.fit-encrypted-backup-v1:".toByteArray(Charsets.UTF_8))
            md.update(secretBytes)
            return md.digest()
        }

        fun deriveKeyFromPassphrase(passphrase: String, salt: ByteArray): ByteArray {
            val spec = PBEKeySpec(passphrase.toCharArray(), salt, 120_000, 256)
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        }

        fun randomBytes(length: Int): ByteArray = ByteArray(length).also { secureRandom.nextBytes(it) }
    }

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    fun putString(key: String, value: String) {
        val secretKey = getOrCreateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val encoded = Base64.encodeToString(iv + ciphertext, Base64.NO_WRAP)
        prefs.edit().putString(key, encoded).apply()
    }

    fun getString(key: String): String? {
        val encoded = prefs.getString(key, null) ?: return null
        return runCatching {
            val blob = Base64.decode(encoded, Base64.NO_WRAP)
            if (blob.size <= GCM_IV_LEN + 16) return null
            val iv = blob.copyOfRange(0, GCM_IV_LEN)
            val ciphertext = blob.copyOfRange(GCM_IV_LEN, blob.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        }.getOrNull()
    }

    fun remove(vararg keys: String) {
        val editor = prefs.edit()
        keys.forEach { editor.remove(it) }
        editor.apply()
    }
}
