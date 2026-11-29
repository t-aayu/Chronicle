package com.chronicle.journal.core.media

import com.chronicle.journal.core.backup.BackupAttachmentDto
import com.chronicle.journal.core.backup.BackupPreferencesDto
import com.chronicle.journal.core.backup.BackupRelationshipsDto
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.security.KeyWrappingBackend
import com.chronicle.journal.core.security.WrappedKeyStorage
import com.chronicle.journal.core.transcription.WhisperAudioFeatures
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import kotlinx.serialization.json.Json
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase2MediaAndFeaturesTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun createTempMediaStore(): Pair<java.io.File, ManagedMediaStore> {
        val dir = Files.createTempDirectory("chronicle_media_unit_").toFile()
        val backend = object : KeyWrappingBackend {
            override fun wrapKey(rawDek: ByteArray): ByteArray = rawDek.map { (it.toInt() xor 0x42).toByte() }.toByteArray()
            override fun unwrapKey(wrappedBlob: ByteArray): ByteArray = wrappedBlob.map { (it.toInt() xor 0x42).toByte() }.toByteArray()
        }
        val storage = object : WrappedKeyStorage {
            private var data: ByteArray? = null
            override fun exists(): Boolean = data != null
            override fun read(): ByteArray? = data?.copyOf()
            override fun write(wrappedBlob: ByteArray) { data = wrappedBlob.copyOf() }
        }
        return dir to ManagedMediaStore(dir, backend, storage)
    }

    @Test
    fun documentImport_acceptsPdfAndMarkdown_andRejectsExecutables() {
        val (dir, store) = createTempMediaStore()
        try {
            val pdfBytes = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\n".encodeToByteArray()
            val pdfRes = store.importDocument({ ByteArrayInputStream(pdfBytes) }, "application/pdf", "briefing.pdf")
            assertTrue(pdfRes is MediaImportResult.Success)
            val pdfMeta = (pdfRes as MediaImportResult.Success).metadata
            assertEquals("application/pdf", pdfMeta.mimeType)

            // Verify random-access ChunkedMediaReader roundtrips exact original bytes
            val reader = store.openChunkedReader(pdfMeta.id.value, pdfMeta.encryptedFileName, pdfMeta.byteSize)!!
            val readBack = ByteArray(pdfBytes.size)
            val n = reader.readAt(0L, readBack, 0, readBack.size)
            reader.close()
            assertEquals(pdfBytes.size, n)
            assertArrayEquals(pdfBytes, readBack)

            // Reject Windows PE/MZ executable disguised as PDF
            val exeBytes = byteArrayOf('M'.code.toByte(), 'Z'.code.toByte(), 0x90.toByte(), 0x00)
            val exeRes = store.importDocument({ ByteArrayInputStream(exeBytes) }, "application/pdf", "payload.exe")
            assertTrue(exeRes is MediaImportResult.Failure)

            // Reject ELF binary
            val elfBytes = byteArrayOf(0x7F, 'E'.code.toByte(), 'L'.code.toByte(), 'F'.code.toByte(), 0x02)
            val elfRes = store.importDocument({ ByteArrayInputStream(elfBytes) }, "application/octet-stream", "bin.so")
            assertTrue(elfRes is MediaImportResult.Failure)

            // Accept Markdown
            val mdBytes = "# Officer Notes\nLine 2".encodeToByteArray()
            val mdRes = store.importDocument({ ByteArrayInputStream(mdBytes) }, "text/markdown", "notes.md")
            assertTrue(mdRes is MediaImportResult.Success)
            assertEquals("text/markdown", (mdRes as MediaImportResult.Success).metadata.mimeType)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun audioImport_acceptsM4aAndSupportsChunkedSeeking() {
        val (dir, store) = createTempMediaStore()
        try {
            // 140 KiB synthetic ftyp M4A payload (> 2 chunks of 64 KiB)
            val audioBytes = ByteArray(140 * 1024) { (it % 251).toByte() }
            audioBytes[4] = 'f'.code.toByte()
            audioBytes[5] = 't'.code.toByte()
            audioBytes[6] = 'y'.code.toByte()
            audioBytes[7] = 'p'.code.toByte()

            val res = store.importAudio({ ByteArrayInputStream(audioBytes) }, "audio/mp4", "voice_note.m4a")
            assertTrue(res is MediaImportResult.Success)
            val meta = (res as MediaImportResult.Success).metadata
            assertEquals("audio/mp4", meta.mimeType)

            val reader = store.openChunkedReader(meta.id.value, meta.encryptedFileName, meta.byteSize)!!
            // Seek directly into chunk #2 (>128 KiB)
            val seekPos = 131_080L
            val slice = ByteArray(64)
            val read = reader.readAt(seekPos, slice, 0, slice.size)
            reader.close()
            assertEquals(64, read)
            assertArrayEquals(audioBytes.copyOfRange(seekPos.toInt(), seekPos.toInt() + 64), slice)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun whisperAudioFeatures_resamplesAndComputesMelSpectrogram() {
        val sampleRate = 44_100
        val oneSec = FloatArray(sampleRate) { i -> kotlin.math.sin(2.0 * Math.PI * 440.0 * i / sampleRate).toFloat() }
        val resampled = WhisperAudioFeatures.resampleTo16k(oneSec, sampleRate)
        assertEquals(16_000, resampled.size)

        val mel = WhisperAudioFeatures.computeLogMelSpectrogram(resampled)
        assertEquals(WhisperAudioFeatures.N_MELS * WhisperAudioFeatures.N_FRAMES, mel.size)
        assertTrue(mel.all { it.isFinite() })
    }

    @Test
    fun phase1PortableBackupJson_decodesCleanlyIntoPhase2Dtos() {
        val phase1AttJson = """
            {"id":"att-1","mediaType":"CHAPTER_COVER","sha256Hex":"abc","mimeType":"image/png","byteSize":100,"archivePath":"attachments/photographs/att-1.bin","createdAtUtc":1000}
        """.trimIndent()
        val att = json.decodeFromString<BackupAttachmentDto>(phase1AttJson)
        assertEquals("att-1", att.id)
        assertEquals(null, att.originalFileName)

        val phase1RelJson = """
            {"entryChapters":[],"entryCollections":[],"entryTags":[]}
        """.trimIndent()
        val rel = json.decodeFromString<BackupRelationshipsDto>(phase1RelJson)
        assertTrue(rel.entryAttachments.isEmpty())
        assertTrue(rel.audioBookmarks.isEmpty())
        assertTrue(rel.entryLocations.isEmpty())

        val phase1PrefJson = """
            {"themeMode":"DARK","dynamicColorEnabled":false,"defaultEditorMode":"RICH_TEXT","trashRetentionDays":30,"selectedSpaceFilter":"ALL"}
        """.trimIndent()
        val pref = json.decodeFromString<BackupPreferencesDto>(phase1PrefJson)
        assertEquals(false, pref.locationTaggingEnabled)
        assertEquals(1.0f, pref.defaultPlaybackSpeed)
    }
}
