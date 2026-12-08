package app.ledgerline.core

import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-encrypted backups. The file is useless without the password, so it is safe to keep in
 * Google Drive or anywhere else. Format: "LDGR" | version | salt(16) | iv(12) | AES-256-GCM(json).
 */
object Backup {
    private val MAGIC = "LDGR".toByteArray()
    private const val VERSION: Byte = 1
    private const val ITERATIONS = 210_000

    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    class WrongPasswordException : Exception("That password doesn't open this backup.")
    class NotABackupException : Exception("This file isn't a Ledgerline backup.")

    private fun key(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, ITERATIONS, 256)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    fun encrypt(data: AppData, password: String): ByteArray {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(12).also(rnd::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(password.toCharArray(), salt), GCMParameterSpec(128, iv))
        c.updateAAD(MAGIC)
        val body = c.doFinal(json.encodeToString(AppData.serializer(), data).toByteArray(Charsets.UTF_8))
        return ByteBuffer.allocate(MAGIC.size + 1 + salt.size + iv.size + body.size)
            .put(MAGIC).put(VERSION).put(salt).put(iv).put(body).array()
    }

    fun decrypt(bytes: ByteArray, password: String): AppData {
        if (bytes.size < 34 || !bytes.copyOfRange(0, 4).contentEquals(MAGIC)) throw NotABackupException()
        val salt = bytes.copyOfRange(5, 21)
        val iv = bytes.copyOfRange(21, 33)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(password.toCharArray(), salt), GCMParameterSpec(128, iv))
        c.updateAAD(MAGIC)
        val plain = try { c.doFinal(bytes, 33, bytes.size - 33) } catch (e: javax.crypto.AEADBadTagException) { throw WrongPasswordException() }
        return json.decodeFromString(AppData.serializer(), plain.toString(Charsets.UTF_8))
    }
}
