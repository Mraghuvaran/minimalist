package com.minimalist.launcher

import com.minimalist.launcher.data.BackupEncryption
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupEncryptionTest {
    private val password = "a unique backup passphrase 🔐".toCharArray()
    private val json = """{"v":2,"favorites":["com.example"],"customNames":{"com.example":"日本語"}}"""

    @Test
    fun `unicode roundtrip preserves exact content and caller password`() {
        val originalPassword = password.copyOf()
        val encrypted = BackupEncryption.encrypt(json, password)
        assertTrue(BackupEncryption.isEncrypted(encrypted))
        assertFalse(encrypted.contains("com.example"))
        assertEquals(json, BackupEncryption.decrypt(encrypted, password))
        assertArrayEquals(originalPassword, password)
    }

    @Test
    fun `every export has independent salt IV and ciphertext`() {
        val first = BackupEncryption.encrypt(json, password).split(':')
        val second = BackupEncryption.encrypt(json, password).split(':')
        assertEquals("1", first[1])
        assertEquals("600000", first[2])
        assertEquals(16, Base64.getDecoder().decode(first[3]).size)
        assertEquals(12, Base64.getDecoder().decode(first[4]).size)
        for (index in 3..5) assertNotEquals(first[index], second[index])
    }

    @Test
    fun `wrong password never returns plaintext to an import caller`() {
        val encrypted = BackupEncryption.encrypt(json, password)
        var importCalls = 0
        assertThrows(BackupEncryption.BackupException::class.java) {
            val plaintext = BackupEncryption.decrypt(encrypted, "wrong backup passphrase".toCharArray())
            if (plaintext.isNotEmpty()) importCalls++
        }
        assertEquals(0, importCalls)
    }

    @Test
    fun `salt IV ciphertext and authentication tag tampering rejected`() {
        val parts = BackupEncryption.encrypt(json, password).split(':')
        for (index in 3..5) {
            val bytes = Base64.getDecoder().decode(parts[index])
            bytes[0] = (bytes[0].toInt() xor 1).toByte()
            val changed = parts.toMutableList().apply { this[index] = Base64.getEncoder().encodeToString(bytes) }
            rejects(changed.joinToString(":"))
        }
        val tagChanged = Base64.getDecoder().decode(parts[5])
        tagChanged[tagChanged.lastIndex] = (tagChanged.last().toInt() xor 1).toByte()
        rejects(parts.take(5).joinToString(":") + ":" + Base64.getEncoder().encodeToString(tagChanged))
    }

    @Test
    fun `version and KDF header tampering rejected`() {
        val encrypted = BackupEncryption.encrypt(json, password)
        rejects(encrypted.replace(":1:", ":2:"))
        // A supported but different work factor still fails authentication.
        rejects(encrypted.replace(":600000:", ":600001:"))
        for (iterations in listOf("0", "-1", "599999", "1000001", "2147483647", "99999999999999", "6e5", "0600000")) {
            rejects(encrypted.replace(":600000:", ":$iterations:"))
        }
    }

    @Test
    fun `malformed envelopes and invalid base64 lengths rejected`() {
        for (input in listOf("", json, "MINIMALIST-BACKUP", "MINIMALIST-BACKUP:1:600000", "MINIMALIST-BACKUP:1:600000:!!!:!!!:!!!")) {
            rejects(input)
        }
        val parts = BackupEncryption.encrypt(json, password).split(':')
        for (index in 3..5) {
            rejects(parts.toMutableList().apply { this[index] = "" }.joinToString(":"))
            rejects(parts.toMutableList().apply { this[index] = "%%%" }.joinToString(":"))
        }
        rejects(parts.toMutableList().apply { this[3] = Base64.getEncoder().encodeToString(ByteArray(17)) }.joinToString(":"))
        rejects(parts.toMutableList().apply { this[4] = Base64.getEncoder().encodeToString(ByteArray(11)) }.joinToString(":"))
        rejects(parts.toMutableList().apply { this[5] = Base64.getEncoder().encodeToString(ByteArray(15)) }.joinToString(":"))
        rejects(parts.joinToString(":") + ":extra")
        rejects(parts.joinToString(":").dropLast(4))
    }

    @Test
    fun `plaintext legacy backups detected without automatic decryption`() {
        assertFalse(BackupEncryption.isEncrypted(json))
        assertFalse(BackupEncryption.isEncrypted("  {\"v\":1}"))
        assertTrue(BackupEncryption.isEncrypted("MINIMALIST-BACKUP:99:damaged"))
    }

    @Test
    fun `short and excessive passwords rejected`() {
        for (length in listOf(0, 11, BackupEncryption.MAX_PASSWORD_LENGTH + 1)) {
            assertThrows(BackupEncryption.BackupException::class.java) {
                BackupEncryption.encrypt(json, CharArray(length) { 'x' })
            }
        }
        val minimum = "twelve chars".toCharArray()
        assertEquals(json, BackupEncryption.decrypt(BackupEncryption.encrypt(json, minimum), minimum))
    }

    @Test
    fun `oversized text and multibyte payload rejected before encryption`() {
        assertThrows(BackupEncryption.BackupException::class.java) {
            BackupEncryption.encrypt("x".repeat(BackupEncryption.MAX_PLAINTEXT_BYTES + 1), password)
        }
        assertThrows(BackupEncryption.BackupException::class.java) {
            BackupEncryption.encrypt("日".repeat(BackupEncryption.MAX_PLAINTEXT_BYTES / 3 + 1), password)
        }
        rejects("x".repeat(BackupEncryption.MAX_FILE_BYTES + 1))
    }

    @Test
    fun `maximum export fits import cap and roundtrips`() {
        val maximum = "x".repeat(BackupEncryption.MAX_PLAINTEXT_BYTES)
        val encrypted = BackupEncryption.encrypt(maximum, password)
        assertTrue(encrypted.toByteArray().size <= BackupEncryption.MAX_FILE_BYTES)
        val read = BackupEncryption.readBounded(ByteArrayInputStream(encrypted.toByteArray()))
        assertEquals(maximum, BackupEncryption.decrypt(read, password))
    }

    @Test
    fun `bounded read accepts exact limit and refuses oversized infinite stream`() {
        val limit = BackupEncryption.MAX_FILE_BYTES
        assertEquals(limit, BackupEncryption.readBounded(ByteArrayInputStream(ByteArray(limit) { 65 })).length)
        var consumed = 0
        val infinite = object : InputStream() {
            override fun read(): Int { consumed++; return 65 }
            override fun read(bytes: ByteArray, offset: Int, length: Int): Int {
                bytes.fill(65, offset, offset + length)
                consumed += length
                return length
            }
        }
        assertThrows(BackupEncryption.BackupException::class.java) { BackupEncryption.readBounded(infinite) }
        assertEquals(limit + 1, consumed) // Only one sentinel byte, never an unbounded readBytes().
    }

    @Test
    fun `bounded read rejects malformed UTF8 and preserves valid legacy content`() {
        assertEquals(json, BackupEncryption.readBounded(ByteArrayInputStream(json.toByteArray())))
        assertThrows(BackupEncryption.BackupException::class.java) {
            BackupEncryption.readBounded(ByteArrayInputStream(byteArrayOf(0xC3.toByte(), 0x28)))
        }
    }

    private fun rejects(text: String) {
        assertThrows(BackupEncryption.BackupException::class.java) { BackupEncryption.decrypt(text, password) }
    }
}
