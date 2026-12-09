package app.lifehelper.core

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Passphrase-protected backup files. AES-256-GCM with a key from PBKDF2-SHA256.
 * Layout: "LHB1" | salt (16) | iv (12) | ciphertext with tag.
 * The passphrase is never stored; without it the file can't be opened.
 */
object Backup {
    private val MAGIC = "LHB1".toByteArray()
    private const val ITERATIONS = 210_000
    const val MIN_PASSPHRASE = 8

    class WrongPassphrase : Exception("Wrong passphrase or damaged file")

    private fun key(pass: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(pass, salt, ITERATIONS, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    fun encrypt(plain: String, pass: CharArray): ByteArray {
        require(pass.size >= MIN_PASSPHRASE) { "Passphrase too short" }
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(pass, salt), GCMParameterSpec(128, iv))
        c.updateAAD(MAGIC)
        return MAGIC + salt + iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
    }

    fun decrypt(data: ByteArray, pass: CharArray): String {
        if (data.size < 4 + 16 + 12 + 16 || !data.copyOfRange(0, 4).contentEquals(MAGIC)) throw WrongPassphrase()
        val salt = data.copyOfRange(4, 20)
        val iv = data.copyOfRange(20, 32)
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key(pass, salt), GCMParameterSpec(128, iv))
            c.updateAAD(MAGIC)
            String(c.doFinal(data, 32, data.size - 32), Charsets.UTF_8)
        } catch (e: javax.crypto.AEADBadTagException) {
            throw WrongPassphrase()
        }
    }
}
