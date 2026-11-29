package com.chronicle.journal.core.backup

import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ResourceLimits
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable

@Serializable
data class BackupSpaceDto(val id: String, val kind: String, val name: String, val description: String)

@Serializable
data class BackupAttachmentDto(
    val id: String,
    val mediaType: String,
    val sha256Hex: String,
    val mimeType: String,
    val byteSize: Long,
    val archivePath: String,
    val width: Int? = null,
    val height: Int? = null,
    val createdAtUtc: Long,
    val originalFileName: String? = null,
    val durationMs: Long? = null,
    val sampleRateHz: Int? = null,
    val codec: String? = null,
    val transcriptText: String? = null,
    val transcriptLanguage: String? = null,
    val transcriptStatus: String? = null,
    val transcriptUpdatedAtUtc: Long? = null,
)

@Serializable
data class BackupChapterDto(
    val id: String,
    val parentChapterId: String?,
    val title: String,
    val description: String,
    val coverAttachmentId: String?,
    val startDate: String,
    val endDate: String?,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Serializable
data class BackupCollectionDto(
    val id: String,
    val title: String,
    val description: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Serializable
data class BackupEntryDto(
    val id: String,
    val title: String?,
    val markdownBody: String,
    val entryType: String,
    val spaceId: String,
    val occurredDate: String,
    val occurredTime: String?,
    val occurredZoneId: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val publishedAtUtc: Long?,
    val status: String,
    val templateId: String?,
    val templateVersion: Int?,
    val version: Long,
    val currentRevisionId: String?,
    val isFavorite: Boolean,
    val isBookmarked: Boolean,
    val excludeFromMemories: Boolean = false,
    val categoryId: String?,
    val archivedAtUtc: Long?,
    val deletedAtUtc: Long?,
    val preTrashStatus: String?,
    val isLocked: Boolean,
)

@Serializable
data class BackupDraftDto(
    val id: String,
    val entryId: String?,
    val title: String?,
    val markdownBody: String,
    val entryType: String,
    val spaceId: String,
    val occurredDate: String,
    val occurredTime: String?,
    val occurredZoneId: String,
    val templateId: String?,
    val templateVersion: Int?,
    val updatedAtUtc: Long,
)

@Serializable
data class BackupRevisionDto(
    val id: String,
    val entryId: String,
    val parentRevisionId: String?,
    val revisionNumber: Int,
    val titleSnapshot: String?,
    val markdownSnapshot: String,
    val entryTypeSnapshot: String,
    val occurredDateSnapshot: String,
    val occurredTimeSnapshot: String?,
    val occurredZoneIdSnapshot: String,
    val isOriginalPublished: Boolean,
    val isMigratedBaseline: Boolean,
    val isPinned: Boolean,
    val hasExternalReference: Boolean,
    val createdAtUtc: Long,
)

@Serializable
data class BackupTemplateDto(
    val id: String,
    val name: String,
    val defaultEntryType: String,
    val latestVersion: Int,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Serializable
data class BackupTemplateVersionDto(
    val id: String,
    val templateId: String,
    val versionNumber: Int,
    val markdownContent: String,
    val promptsJson: String,
    val createdAtUtc: Long,
)

@Serializable
data class BackupTagDto(val id: String, val name: String, val normalizedName: String, val createdAtUtc: Long)

@Serializable
data class BackupCategoryDto(val id: String, val name: String, val normalizedName: String, val createdAtUtc: Long)

@Serializable
data class BackupDeletedMarkerDto(val entryId: String, val deletedAtUtc: Long)

@Serializable
data class BackupCrossRefDto(val entryId: String, val targetId: String)

@Serializable
data class BackupAttachmentRefDto(
    val ownerId: String,
    val attachmentId: String,
    val sortOrder: Int,
    val caption: String? = null,
    val displayLabel: String? = null,
    val createdAtUtc: Long = 0L,
)

@Serializable
data class BackupAudioBookmarkDto(
    val id: String,
    val attachmentId: String,
    val positionMs: Long,
    val label: String? = null,
    val createdAtUtc: Long,
)

@Serializable
data class BackupLocationDto(
    val ownerId: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float? = null,
    val placeName: String? = null,
    val source: String,
    val capturedAtUtc: Long,
)

@Serializable
data class BackupRelationshipsDto(
    val entryChapters: List<BackupCrossRefDto>,
    val entryCollections: List<BackupCrossRefDto>,
    val entryTags: List<BackupCrossRefDto>,
    val entryAttachments: List<BackupAttachmentRefDto> = emptyList(),
    val draftAttachments: List<BackupAttachmentRefDto> = emptyList(),
    val revisionAttachments: List<BackupAttachmentRefDto> = emptyList(),
    val audioBookmarks: List<BackupAudioBookmarkDto> = emptyList(),
    val entryLocations: List<BackupLocationDto> = emptyList(),
    val draftLocations: List<BackupLocationDto> = emptyList(),
)

@Serializable
data class BackupPreferencesDto(
    val themeMode: String,
    val dynamicColorEnabled: Boolean,
    val defaultEditorMode: String,
    val trashRetentionDays: Int?,
    val selectedSpaceFilter: String,
    val locationTaggingEnabled: Boolean = false,
    val preferPreciseLocation: Boolean = false,
    val defaultPlaybackSpeed: Float = 1.0f,
    val preferredTranscriptionLanguage: String = "auto",
    val memoriesEnabled: Boolean = true,
)

@Serializable
data class BackupReflectionMetadataDto(
    val entryId: String,
    val reflectionKind: String,
    val periodStartDate: String,
    val periodEndDate: String,
    val systemTemplateId: String? = null,
    val templateTitleSnapshot: String? = null,
    val referencedEntryIdsJson: String = "[]",
    val isCompleted: Boolean = true,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Serializable
data class BackupLessonDto(
    val id: String,
    val title: String,
    val description: String,
    val contextText: String? = null,
    val practicalTakeaway: String? = null,
    val sourceEntryId: String? = null,
    val sourceRevisionId: String? = null,
    val sourceExcerpt: String? = null,
    val categoryId: String? = null,
    val spaceId: String,
    val isFavorite: Boolean = false,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Serializable
data class BackupDecisionDto(
    val id: String,
    val entryId: String? = null,
    val title: String,
    val decisionDate: String,
    val contextStatement: String,
    val alternativesJson: String = "[]",
    val chosenOption: String,
    val rationale: String,
    val assumptions: String? = null,
    val expectedOutcome: String? = null,
    val risks: String? = null,
    val confidenceLevel: Int? = null,
    val status: String,
    val categoryId: String? = null,
    val spaceId: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Serializable
data class BackupDecisionReviewDto(
    val id: String,
    val decisionId: String,
    val scheduledDate: String,
    val completedDate: String? = null,
    val status: String,
    val observedOutcome: String? = null,
    val outcomeComparison: String? = null,
    val assumptionsOutcome: String? = null,
    val lessonsLearned: String? = null,
    val decisionRemainsAppropriate: Boolean? = null,
    val followUpAction: String? = null,
    val sourceEntryIdsJson: String = "[]",
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Serializable
data class BackupFutureLetterDto(
    val id: String,
    val entryId: String,
    val titleSnapshot: String? = null,
    val writtenDate: String,
    val revealDate: String,
    val spaceId: String,
    val status: String,
    val openedAtUtc: Long? = null,
    val openedEarly: Boolean = false,
    val followUpNote: String? = null,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Serializable
data class BackupLocalReminderDto(
    val id: String,
    val kind: String,
    val targetId: String,
    val triggerDate: String,
    val status: String,
    val workName: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Serializable
data class BackupPhase3BundleDto(
    val reflections: List<BackupReflectionMetadataDto> = emptyList(),
    val lessons: List<BackupLessonDto> = emptyList(),
    val lessonTags: List<BackupCrossRefDto> = emptyList(),
    val decisions: List<BackupDecisionDto> = emptyList(),
    val decisionReviews: List<BackupDecisionReviewDto> = emptyList(),
    val decisionTags: List<BackupCrossRefDto> = emptyList(),
    val futureLetters: List<BackupFutureLetterDto> = emptyList(),
    val localReminders: List<BackupLocalReminderDto> = emptyList(),
)

/**
 * Bounded-memory streaming AEAD container (CHR2) using PBKDF2-HMAC-SHA256 + chunked AES-256-GCM.
 * Authenticates header + chunk index + finality on every 64 KiB chunk.
 */
object StreamingChronicleContainer {
    private val MAGIC = byteArrayOf('C'.code.toByte(), 'H'.code.toByte(), 'R'.code.toByte(), '2'.code.toByte())
    const val CONTAINER_FORMAT_VERSION: Short = 2
    private const val KDF_PBKDF2_SHA256: Byte = 1
    private const val CIPHER_AES_256_GCM_CHUNKED: Byte = 2
    private const val SALT_BYTES = 32
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    const val DEFAULT_ITERATIONS = 210_000
    private const val CHUNK_SIZE = ResourceLimits.STREAM_BUFFER_BYTES

    fun encryptStream(
        plaintextInput: InputStream,
        encryptedOutput: OutputStream,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        secureRandom: SecureRandom = SecureRandom(),
    ) {
        require(password.isNotEmpty()) { "Backup password must not be empty." }
        require(iterations >= 100_000) { "KDF iteration count below minimum." }

        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val header = buildHeader(iterations, salt)
        val key = deriveAesKey(password, salt, iterations)

        val out = DataOutputStream(BufferedOutputStream(encryptedOutput, CHUNK_SIZE))
        out.write(header)

        val buffer = ByteArray(CHUNK_SIZE)
        var chunkIndex = 0
        while (true) {
            val read = readFullChunkOrEof(plaintextInput, buffer)
            if (read <= 0) break
            writeChunk(out, key, header, chunkIndex++, false, buffer, read, secureRandom)
        }
        // Final 0-byte chunk authenticates stream completion and prevents silent truncation
        writeChunk(out, key, header, chunkIndex, true, ByteArray(0), 0, secureRandom)
        out.flush()
    }

    fun decryptStream(
        encryptedInput: InputStream,
        plaintextOutput: OutputStream,
        password: CharArray,
    ) {
        require(password.isNotEmpty()) { "Backup password must not be empty." }

        val input = DataInputStream(BufferedInputStream(encryptedInput, CHUNK_SIZE))
        val headerSize = 4 + 2 + 1 + 4 + SALT_BYTES + 1 + 4
        val header = ByteArray(headerSize)
        input.readFully(header)

        val buf = ByteBuffer.wrap(header)
        val magic = ByteArray(4).also { buf.get(it) }
        require(magic.contentEquals(MAGIC)) { "Not a valid Chronicle v2 encrypted archive." }

        val version = buf.short
        require(version == CONTAINER_FORMAT_VERSION) { "Unsupported container version: $version" }

        val kdfId = buf.get()
        require(kdfId == KDF_PBKDF2_SHA256) { "Unsupported KDF: $kdfId" }

        val iterations = buf.int
        require(iterations >= 100_000) { "Insecure KDF iteration count: $iterations" }

        val salt = ByteArray(SALT_BYTES).also { buf.get(it) }
        val cipherId = buf.get()
        require(cipherId == CIPHER_AES_256_GCM_CHUNKED) { "Unsupported cipher: $cipherId" }

        val chunkSize = buf.int
        require(chunkSize in 1024..(1024 * 1024)) { "Unsupported chunk size: $chunkSize" }

        val key = deriveAesKey(password, salt, iterations)

        var expectedChunk = 0
        var sawFinal = false
        while (!sawFinal) {
            val chunkIndex = try {
                input.readInt()
            } catch (e: EOFException) {
                throw IllegalStateException("Archive is truncated before completion.", e)
            }
            require(chunkIndex == expectedChunk) { "Archive chunk ordering mismatch." }
            val isFinal = input.readBoolean()
            val ivLen = input.readInt()
            require(ivLen == IV_BYTES) { "Invalid chunk IV length." }
            val iv = ByteArray(ivLen).also { input.readFully(it) }
            val cipherLen = input.readInt()
            require(cipherLen in 16..(chunkSize + 32)) { "Invalid encrypted chunk length." }
            val ciphertext = ByteArray(cipherLen).also { input.readFully(it) }

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(buildChunkAad(header, chunkIndex, isFinal))
            val plain = cipher.doFinal(ciphertext)
            if (plain.isNotEmpty()) {
                plaintextOutput.write(plain)
            }
            sawFinal = isFinal
            expectedChunk++
        }
        plaintextOutput.flush()
    }

    private fun buildHeader(iterations: Int, salt: ByteArray): ByteArray {
        val headerSize = 4 + 2 + 1 + 4 + SALT_BYTES + 1 + 4
        return ByteBuffer.allocate(headerSize)
            .put(MAGIC)
            .putShort(CONTAINER_FORMAT_VERSION)
            .put(KDF_PBKDF2_SHA256)
            .putInt(iterations)
            .put(salt)
            .put(CIPHER_AES_256_GCM_CHUNKED)
            .putInt(CHUNK_SIZE)
            .array()
    }

    private fun writeChunk(
        out: DataOutputStream,
        key: SecretKeySpec,
        header: ByteArray,
        chunkIndex: Int,
        isFinal: Boolean,
        plain: ByteArray,
        len: Int,
        secureRandom: SecureRandom,
    ) {
        val iv = ByteArray(IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(buildChunkAad(header, chunkIndex, isFinal))
        val ciphertext = cipher.doFinal(plain, 0, len)

        out.writeInt(chunkIndex)
        out.writeBoolean(isFinal)
        out.writeInt(iv.size)
        out.write(iv)
        out.writeInt(ciphertext.size)
        out.write(ciphertext)
    }

    private fun buildChunkAad(header: ByteArray, chunkIndex: Int, isFinal: Boolean): ByteArray =
        ByteBuffer.allocate(header.size + 5)
            .put(header)
            .putInt(chunkIndex)
            .put(if (isFinal) 1.toByte() else 0.toByte())
            .array()

    private fun deriveAesKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password, salt, iterations, 256)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun readFullChunkOrEof(stream: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = stream.read(buffer, total, buffer.size - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    fun writeZipEntryWithSha256(
        zos: ZipOutputStream,
        path: String,
        checksums: MutableMap<String, String>,
        writer: (OutputStream) -> Unit,
    ): Long {
        require(ChronicleArchiveSpike.isSafeArchiveEntryPath(path)) { "Unsafe archive path: $path" }
        zos.putNextEntry(ZipEntry(path))
        val digest = MessageDigest.getInstance("SHA-256")
        var byteCount = 0L
        val countingOut = object : OutputStream() {
            override fun write(b: Int) {
                zos.write(b)
                digest.update(b.toByte())
                byteCount = ResourceLimits.checkedAdd(byteCount, 1L)
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                zos.write(b, off, len)
                digest.update(b, off, len)
                byteCount = ResourceLimits.checkedAdd(byteCount, len.toLong())
            }
        }
        writer(countingOut)
        zos.closeEntry()
        checksums[path] = digest.digest().joinToString("") { "%02x".format(it) }
        return byteCount
    }

    fun extractVerifiedZipToDir(
        zipFile: File,
        targetDir: File,
        profile: ResourceLimits.ArchiveResourceProfile,
    ): Map<String, File> {
        targetDir.mkdirs()
        val extracted = linkedMapOf<String, File>()
        var expandedBytes = 0L
        var fileCount = 0
        val buffer = ByteArray(CHUNK_SIZE)

        ZipInputStream(BufferedInputStream(zipFile.inputStream())).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                require(!entry.isDirectory) { "Unexpected directory entry in archive: ${entry.name}" }
                require(ChronicleArchiveSpike.isSafeArchiveEntryPath(entry.name)) {
                    "Unsafe path in archive: ${entry.name}"
                }
                require(!extracted.containsKey(entry.name)) { "Duplicate entry in archive: ${entry.name}" }

                fileCount++
                val outFile = File(targetDir, entry.name)
                val canonicalRoot = targetDir.canonicalPath + File.separator
                require(outFile.canonicalPath.startsWith(canonicalRoot)) {
                    "Path escapes staging directory: ${entry.name}"
                }
                outFile.parentFile?.mkdirs()

                BufferedOutputStream(outFile.outputStream()).use { fos ->
                    while (true) {
                        val read = zis.read(buffer)
                        if (read <= 0) break
                        expandedBytes = ResourceLimits.checkedAdd(expandedBytes, read.toLong())
                        val limitCheck = ResourceLimits.validateArchiveLimits(expandedBytes, fileCount, profile)
                        require(limitCheck is ResourceLimits.ValidationResult.Valid) {
                            (limitCheck as ResourceLimits.ValidationResult.Invalid).reason
                        }
                        fos.write(buffer, 0, read)
                    }
                }
                extracted[entry.name] = outFile
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return extracted
    }
}
