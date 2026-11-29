package com.chronicle.journal.core.backup

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.GeneralSecurityException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EarlyPortableRecoveryTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun streamingContainer_roundtripsMultiChunkPayload() {
        // 150 KiB spans multiple 64 KiB chunks + final 0-byte authenticating chunk
        val plaintext = ByteArray(150 * 1024) { (it * 31 + 7).toByte() }
        val password = "Strong-Officer-Passphrase!".toCharArray()

        val encryptedOut = ByteArrayOutputStream()
        StreamingChronicleContainer.encryptStream(
            plaintextInput = ByteArrayInputStream(plaintext),
            encryptedOutput = encryptedOut,
            password = password,
            iterations = 100_000,
        )
        val encrypted = encryptedOut.toByteArray()

        assertTrue(encrypted.size > plaintext.size)
        assertEquals('C'.code.toByte(), encrypted[0])
        assertEquals('H'.code.toByte(), encrypted[1])
        assertEquals('R'.code.toByte(), encrypted[2])
        assertEquals('2'.code.toByte(), encrypted[3])

        val decryptedOut = ByteArrayOutputStream()
        StreamingChronicleContainer.decryptStream(
            encryptedInput = ByteArrayInputStream(encrypted),
            plaintextOutput = decryptedOut,
            password = password.copyOf(),
        )

        assertArrayEquals(plaintext, decryptedOut.toByteArray())
    }

    @Test(expected = GeneralSecurityException::class)
    fun streamingContainer_wrongPassword_throwsSecurityException() {
        val plaintext = "Classified personal journal".encodeToByteArray()
        val encryptedOut = ByteArrayOutputStream()
        StreamingChronicleContainer.encryptStream(
            plaintextInput = ByteArrayInputStream(plaintext),
            encryptedOutput = encryptedOut,
            password = "correct-password".toCharArray(),
            iterations = 100_000,
        )

        StreamingChronicleContainer.decryptStream(
            encryptedInput = ByteArrayInputStream(encryptedOut.toByteArray()),
            plaintextOutput = ByteArrayOutputStream(),
            password = "wrong-password".toCharArray(),
        )
    }

    @Test(expected = Exception::class)
    fun streamingContainer_truncatedStream_failsVerification() {
        val plaintext = ByteArray(70 * 1024) { 42 }
        val password = "truncate-test-password".toCharArray()
        val encryptedOut = ByteArrayOutputStream()
        StreamingChronicleContainer.encryptStream(
            plaintextInput = ByteArrayInputStream(plaintext),
            encryptedOutput = encryptedOut,
            password = password,
            iterations = 100_000,
        )

        val full = encryptedOut.toByteArray()
        // Drop the final authenticating chunk
        val truncated = full.copyOf(full.size - 20)
        StreamingChronicleContainer.decryptStream(
            encryptedInput = ByteArrayInputStream(truncated),
            plaintextOutput = ByteArrayOutputStream(),
            password = password,
        )
    }

    @Test(expected = GeneralSecurityException::class)
    fun streamingContainer_tamperedCiphertext_failsVerification() {
        val plaintext = "Tamper detection check".encodeToByteArray()
        val password = "tamper-test-password".toCharArray()
        val encryptedOut = ByteArrayOutputStream()
        StreamingChronicleContainer.encryptStream(
            plaintextInput = ByteArrayInputStream(plaintext),
            encryptedOutput = encryptedOut,
            password = password,
            iterations = 100_000,
        )

        val tampered = encryptedOut.toByteArray()
        tampered[tampered.size - 10] = (tampered[tampered.size - 10].toInt() xor 0xFF).toByte()
        StreamingChronicleContainer.decryptStream(
            encryptedInput = ByteArrayInputStream(tampered),
            plaintextOutput = ByteArrayOutputStream(),
            password = password,
        )
    }

    @Test
    fun portableManifestAndDtos_roundtripThroughJson() {
        val manifest = ChronicleManifest(
            formatVersion = 2,
            minimumReaderVersion = 2,
            archiveUuid = "arch-uuid-123",
            appVersionName = "0.1.4-phase1c",
            appVersionCode = 4,
            createdAtUtc = "2026-11-29T08:00:00Z",
            entityCounts = mapOf("entries" to 2, "drafts" to 1, "chapters" to 2, "collections" to 1),
            attachmentCount = 1,
            logicalUncompressedBytes = 4096L,
            checksumAlgorithm = "SHA-256",
            encryptionFormat = "PBKDF2-HMAC-SHA256+AES-256-GCM-CHUNKED",
        )
        val encoded = json.encodeToString(manifest)
        val decoded = json.decodeFromString<ChronicleManifest>(encoded)
        assertEquals(manifest, decoded)

        val chapters = listOf(
            BackupChapterDto(
                id = "ch-1",
                parentChapterId = null,
                title = "Academy",
                description = "Foundation",
                coverAttachmentId = "att-1",
                startDate = "2024-01-01",
                endDate = null,
                createdAtUtc = 1000L,
                updatedAtUtc = 2000L,
            ),
        )
        assertEquals(chapters, json.decodeFromString<List<BackupChapterDto>>(json.encodeToString(chapters)))
    }
}
