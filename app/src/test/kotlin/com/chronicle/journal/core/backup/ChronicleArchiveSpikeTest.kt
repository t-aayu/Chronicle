package com.chronicle.journal.core.backup

import com.chronicle.journal.core.common.ChronicleId
import javax.crypto.AEADBadTagException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChronicleArchiveSpikeTest {
    private val sampleManifest = ChronicleManifest(
        archiveUuid = ChronicleId.random().value,
        appVersionName = "0.1.1-phase0",
        appVersionCode = 2,
        createdAtUtc = "2026-11-27T10:00:00Z",
        entityCounts = mapOf("entries" to 1, "chapters" to 1),
        attachmentCount = 1,
        logicalUncompressedBytes = 128L,
    )

    @Test
    fun encryptAndDecrypt_roundTripsManifestAndPayloads() {
        val password = "Strong-Officer-Password-2026!".toCharArray()
        val entryJson = """{"id":"${ChronicleId.random().value}","body":"हिन्दी & English"}""".encodeToByteArray()
        val photoBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())

        val encrypted = ChronicleArchiveSpike.encryptArchive(
            manifest = sampleManifest,
            entries = mapOf(
                "data/entries.json" to entryJson,
                "attachments/photographs/sample.jpg" to photoBytes,
            ),
            password = password,
            iterations = 100_000,
        )

        val (decodedManifest, decodedFiles) = ChronicleArchiveSpike.decryptArchive(encrypted, password)
        assertEquals(sampleManifest, decodedManifest)
        assertArrayEquals(entryJson, decodedFiles["data/entries.json"])
        assertArrayEquals(photoBytes, decodedFiles["attachments/photographs/sample.jpg"])
        assertEquals(
            ChronicleArchiveSpike.sha256Hex(photoBytes),
            ChronicleArchiveSpike.sha256Hex(decodedFiles.getValue("attachments/photographs/sample.jpg")),
        )
    }

    @Test(expected = AEADBadTagException::class)
    fun decrypt_rejectsWrongPassword() {
        val encrypted = ChronicleArchiveSpike.encryptArchive(
            manifest = sampleManifest,
            entries = mapOf("data/entries.json" to "{}".encodeToByteArray()),
            password = "correct-password".toCharArray(),
            iterations = 100_000,
        )
        ChronicleArchiveSpike.decryptArchive(encrypted, "wrong-password".toCharArray())
    }

    @Test(expected = AEADBadTagException::class)
    fun decrypt_detectsTamperedCiphertext() {
        val password = "correct-password".toCharArray()
        val encrypted = ChronicleArchiveSpike.encryptArchive(
            manifest = sampleManifest,
            entries = mapOf("data/entries.json" to "{}".encodeToByteArray()),
            password = password,
            iterations = 100_000,
        )
        encrypted[encrypted.lastIndex] = (encrypted.last().toInt() xor 0xFF).toByte()
        ChronicleArchiveSpike.decryptArchive(encrypted, password)
    }

    @Test(expected = AEADBadTagException::class)
    fun decrypt_detectsTamperedAuthenticatedHeader() {
        val password = "correct-password".toCharArray()
        val encrypted = ChronicleArchiveSpike.encryptArchive(
            manifest = sampleManifest,
            entries = mapOf("data/entries.json" to "{}".encodeToByteArray()),
            password = password,
            iterations = 100_000,
        )
        // Flip a bit in the salt region of the authenticated header
        encrypted[15] = (encrypted[15].toInt() xor 0x01).toByte()
        ChronicleArchiveSpike.decryptArchive(encrypted, password)
    }

    @Test
    fun pathValidation_rejectsZipSlipAndInvalidPaths() {
        assertTrue(ChronicleArchiveSpike.isSafeArchiveEntryPath("data/entries.json"))
        assertFalse(ChronicleArchiveSpike.isSafeArchiveEntryPath("../escape.json"))
        assertFalse(ChronicleArchiveSpike.isSafeArchiveEntryPath("/etc/passwd"))
        assertFalse(ChronicleArchiveSpike.isSafeArchiveEntryPath("data\\windows.json"))
        assertFalse(ChronicleArchiveSpike.isSafeArchiveEntryPath("C:/evil.json"))
        assertFalse(ChronicleArchiveSpike.isSafeArchiveEntryPath("data//entries.json"))
    }
}
