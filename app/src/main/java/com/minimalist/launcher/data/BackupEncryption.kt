package com.minimalist.launcher.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Portable, JVM-testable backup envelope (not the inner backup JSON version).
 * Format: magic:version:PBKDF2-iterations:base64-salt:base64-IV:base64-ciphertext-and-tag.
 * Version 1 fixes AES-256-GCM, a 128-bit tag and PBKDF2-HMAC-SHA256. The entire header
 * is authenticated as AAD. Validate all attacker-controlled work factors and sizes before KDF.
 * Call on a worker dispatcher. Password ownership remains with the caller; never log it.
 */
object BackupEncryption {
    const val MAX_FILE_BYTES = 2 * 1024 * 1024
    // Leave room for base64 expansion, header and authentication tag in the 2 MiB file cap.
    const val MAX_PLAINTEXT_BYTES = 1536 * 1024 - 1024
    const val MIN_PASSWORD_LENGTH = 12
    const val MAX_PASSWORD_LENGTH = 1024
    private const val MAGIC = "MINIMALIST-BACKUP"
    private const val VERSION = "1"
    private const val ITERATIONS = 600_000
    private const val MAX_ITERATIONS = 1_000_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BYTES = 16
    private val random = SecureRandom()

    class BackupException(message: String) : IllegalArgumentException(message)

    fun isEncrypted(text: String): Boolean = text.trimStart().startsWith(MAGIC)

    fun encrypt(json: String, password: CharArray): String {
        validatePassword(password)
        checkSize(json, MAX_PLAINTEXT_BYTES)
        val plaintext = json.toByteArray(Charsets.UTF_8)
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val header = "$MAGIC:$VERSION:$ITERATIONS:${encode(salt)}:${encode(iv)}"
        try {
            val cipher = cipher(Cipher.ENCRYPT_MODE, password, salt, iv, ITERATIONS, header)
            return "$header:${encode(cipher.doFinal(plaintext))}".also {
                checkSize(it, MAX_FILE_BYTES)
            }
        } finally {
            plaintext.fill(0)
        }
    }

    /** Returns plaintext only after authentication succeeds. Never falls back to plaintext. */
    fun decrypt(envelope: String, password: CharArray): String {
        validatePassword(password)
        checkSize(envelope, MAX_FILE_BYTES)
        val parts = envelope.split(':', limit = 7)
        if (parts.size != 6 || parts[0] != MAGIC || parts[1] != VERSION) {
            throw BackupException("Invalid or unsupported encrypted backup.")
        }
        val iterations = parts[2].toIntOrNull()
        if (iterations == null || iterations !in ITERATIONS..MAX_ITERATIONS ||
            iterations.toString() != parts[2]
        ) throw BackupException("Unsupported backup encryption parameters.")
        val salt = decode(parts[3], SALT_BYTES, SALT_BYTES)
        val iv = decode(parts[4], IV_BYTES, IV_BYTES)
        val ciphertext = decode(parts[5], TAG_BYTES, MAX_PLAINTEXT_BYTES + TAG_BYTES)
        val header = parts.take(5).joinToString(":")
        val plaintext = try {
            cipher(Cipher.DECRYPT_MODE, password, salt, iv, iterations, header).doFinal(ciphertext)
        } catch (_: GeneralSecurityException) {
            // Deliberately do not distinguish incorrect passwords from authentication failures.
            throw BackupException("Wrong passphrase or damaged backup. Nothing was restored.")
        }
        return try {
            decodeUtf8(plaintext)
        } finally {
            plaintext.fill(0)
        }
    }

    /** Reads at most the limit plus one sentinel byte; does not close the caller-owned stream. */
    fun readBounded(input: InputStream): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer, 0, minOf(buffer.size, MAX_FILE_BYTES - output.size() + 1))
            if (count < 0) break
            if (count == 0) {
                val next = input.read()
                if (next < 0) break
                if (output.size() == MAX_FILE_BYTES) throw BackupException("Backup exceeds the 2 MiB limit.")
                output.write(next)
            } else {
                if (output.size() + count > MAX_FILE_BYTES) throw BackupException("Backup exceeds the 2 MiB limit.")
                output.write(buffer, 0, count)
            }
        }
        return decodeUtf8(output.toByteArray())
    }

    private fun validatePassword(password: CharArray) {
        if (password.size !in MIN_PASSWORD_LENGTH..MAX_PASSWORD_LENGTH) {
            throw BackupException("Use a passphrase of 12–1024 characters.")
        }
    }

    private fun checkSize(text: String, maximum: Int) {
        if (text.length > maximum || text.toByteArray(Charsets.UTF_8).size > maximum) {
            throw BackupException("Backup is too large.")
        }
    }

    private fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun decode(text: String, minimum: Int, maximum: Int): ByteArray {
        if (text.length > ((maximum + 2) / 3) * 4) throw BackupException("Invalid encrypted backup size.")
        val bytes = try {
            Base64.getDecoder().decode(text)
        } catch (_: IllegalArgumentException) {
            throw BackupException("Invalid encrypted backup encoding.")
        }
        if (bytes.size !in minimum..maximum || encode(bytes) != text) {
            throw BackupException("Invalid encrypted backup field.")
        }
        return bytes
    }

    private fun decodeUtf8(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (_: java.nio.charset.CharacterCodingException) {
        throw BackupException("Backup is not valid UTF-8 text.")
    }

    private fun cipher(
        mode: Int,
        password: CharArray,
        salt: ByteArray,
        iv: ByteArray,
        iterations: Int,
        header: String
    ): Cipher {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        val key = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BYTES * 8, iv))
                updateAAD(header.toByteArray(Charsets.UTF_8))
            }
        } finally {
            key.fill(0)
        }
    }
}
