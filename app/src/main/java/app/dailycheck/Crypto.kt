package app.dailycheck

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypts the app's data file with an AES-256-GCM key that lives in the Android Keystore
 * (secure hardware on most phones). The key never leaves the device and can't be exported.
 */
object LocalCrypto {
    private const val ALIAS = "dailycheck_data_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_SIZE = 12

    private fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun newKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return generator.generateKey()
    }

    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: newKey())
        return cipher.iv + cipher.doFinal(plain)
    }

    fun decrypt(blob: ByteArray): ByteArray {
        // Never make a new key here: it would replace the one that can read the data.
        val key = existingKey() ?: error("The data key is missing")
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob, 0, IV_SIZE))
        return cipher.doFinal(blob, IV_SIZE, blob.size - IV_SIZE)
    }
}

/** Password-protected backup files (PBKDF2-SHA256 + AES-256-GCM), restorable on any phone. */
object BackupCrypto {
    private const val FORMAT = "DCB2"
    private const val MAGIC_SIZE = 4

    /** PBKDF2 rounds by file format. DCB1 files come from version 1.0. */
    private val ITERATIONS = mapOf("DCB1" to 150_000, FORMAT to 600_000)
    private const val SALT_SIZE = 16
    private const val IV_SIZE = 12

    class WrongPasswordException : Exception("Wrong password or not a DailyCheck backup")

    fun encrypt(plain: ByteArray, password: String): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_SIZE).also(random::nextBytes)
        val iv = ByteArray(IV_SIZE).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, derive(password, salt, ITERATIONS.getValue(FORMAT)), GCMParameterSpec(128, iv))
        return FORMAT.toByteArray() + salt + iv + cipher.doFinal(plain)
    }

    fun decrypt(blob: ByteArray, password: String): ByteArray {
        val header = MAGIC_SIZE + SALT_SIZE + IV_SIZE
        if (blob.size <= header) throw WrongPasswordException()
        val iterations = ITERATIONS[blob.decodeToString(0, MAGIC_SIZE)] ?: throw WrongPasswordException()
        val salt = blob.copyOfRange(MAGIC_SIZE, MAGIC_SIZE + SALT_SIZE)
        val iv = blob.copyOfRange(MAGIC_SIZE + SALT_SIZE, header)
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, derive(password, salt, iterations), GCMParameterSpec(128, iv))
            cipher.doFinal(blob, header, blob.size - header)
        } catch (e: javax.crypto.AEADBadTagException) {
            throw WrongPasswordException()
        }
    }

    private fun derive(password: String, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }
}
