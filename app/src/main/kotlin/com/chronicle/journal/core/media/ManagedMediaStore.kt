package com.chronicle.journal.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ResourceLimits
import com.chronicle.journal.core.security.AndroidKeystoreWrappingBackend
import com.chronicle.journal.core.security.FileWrappedKeyStorage
import com.chronicle.journal.core.security.KeyWrappingBackend
import com.chronicle.journal.core.security.WrappedKeyStorage
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class ImportedMediaMetadata(
    val id: ChronicleId,
    val sha256Hex: String,
    val mimeType: String,
    val byteSize: Long,
    val encryptedFileName: String,
    val thumbnailFileName: String?,
    val width: Int?,
    val height: Int?,
    val originalFileName: String? = null,
)

sealed interface MediaImportResult {
    data class Success(val metadata: ImportedMediaMetadata) : MediaImportResult
    data class Failure(val error: ChronicleError) : MediaImportResult
}

/**
 * Manages device-local encrypted media blobs and thumbnails using chunked AES-256-GCM
 * (64 KiB chunks, unique IV per chunk, AAD binding attachment UUID + chunk index + finality).
 * Uses a Keystore-wrapped 256-bit DEK_MEDIA independent of DEK_DB.
 */
class ManagedMediaStore(
    private val mediaRootDir: File,
    private val wrappingBackend: KeyWrappingBackend,
    private val keyStorage: WrappedKeyStorage,
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    private val blobsDir = File(mediaRootDir, "blobs").apply { mkdirs() }
    private val thumbsDir = File(mediaRootDir, "thumbs").apply { mkdirs() }
    private val stagingDir = File(mediaRootDir, "staging").apply { mkdirs() }

    private fun resolveMediaKey(): SecretKeySpec {
        val existingWrapped = keyStorage.read()
        val rawKey = if (existingWrapped != null) {
            wrappingBackend.unwrapKey(existingWrapped)
        } else {
            val fresh = ByteArray(32).also { secureRandom.nextBytes(it) }
            keyStorage.write(wrappingBackend.wrapKey(fresh))
            fresh
        }
        return SecretKeySpec(rawKey, "AES")
    }

    fun importEncryptedPhoto(
        openInputStream: () -> InputStream?,
        declaredMimeType: String?,
    ): MediaImportResult {
        val mediaId = ChronicleId.random()
        val encFileName = "${mediaId.value}.enc"
        val thumbFileName = "${mediaId.value}.thumb.enc"
        val stagedBlob = File(stagingDir, "$encFileName.tmp")
        val stagedThumb = File(stagingDir, "$thumbFileName.tmp")
        val finalBlob = File(blobsDir, encFileName)
        val finalThumb = File(thumbsDir, thumbFileName)

        return try {
            val key = resolveMediaKey()
            val input = openInputStream()
                ?: return MediaImportResult.Failure(ChronicleError.StorageUnavailable("Unable to read selected image."))

            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            var detectedMime: String? = null

            input.use { stream ->
                DataOutputStream(stagedBlob.outputStream().buffered()).use { out ->
                    out.write(MEDIA_MAGIC)
                    val buffer = ByteArray(ResourceLimits.STREAM_BUFFER_BYTES)
                    var chunkIndex = 0
                    while (true) {
                        val read = readFullyOrEof(stream, buffer)
                        if (read <= 0) break

                        if (chunkIndex == 0) {
                            detectedMime = sniffImageMime(buffer, read) ?: declaredMimeType
                            if (detectedMime == null || !detectedMime!!.startsWith("image/")) {
                                throw IllegalArgumentException("Selected file is not a supported image.")
                            }
                        }

                        totalBytes = ResourceLimits.checkedAdd(totalBytes, read.toLong())
                        if (totalBytes > ResourceLimits.MAX_PHOTO_BYTES) {
                            throw IllegalStateException(
                                "Photograph exceeds the ${ResourceLimits.MAX_PHOTO_BYTES / ResourceLimits.MIB} MiB limit.",
                            )
                        }
                        digest.update(buffer, 0, read)
                        writeEncryptedChunk(out, key, mediaId.value, chunkIndex++, false, buffer, 0, read)
                    }
                    if (totalBytes == 0L) {
                        throw IllegalArgumentException("Selected photograph is empty.")
                    }
                    // Final empty marker chunk to authenticate stream termination
                    writeEncryptedChunk(out, key, mediaId.value, chunkIndex, true, ByteArray(0), 0, 0)
                }
            }

            val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }

            // Generate bounded encrypted thumbnail without loading full uncompressed bitmap
            var thumbCreated = false
            var imgWidth: Int? = null
            var imgHeight: Int? = null
            val rawBytesForThumb = if (totalBytes <= 16L * ResourceLimits.MIB) {
                decryptBlobToBytes(stagedBlob, mediaId.value, key)
            } else null

            if (rawBytesForThumb != null) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(rawBytesForThumb, 0, rawBytesForThumb.size, bounds)
                if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    imgWidth = bounds.outWidth
                    imgHeight = bounds.outHeight
                    val sample = calculateInSampleSize(
                        bounds.outWidth,
                        bounds.outHeight,
                        ResourceLimits.THUMBNAIL_MAX_DIMENSION_PX,
                    )
                    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
                    val bmp = BitmapFactory.decodeByteArray(rawBytesForThumb, 0, rawBytesForThumb.size, decodeOpts)
                    if (bmp != null) {
                        val thumbBytes = ByteArrayOutputStream().use { baos ->
                            bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                            bmp.recycle()
                            baos.toByteArray()
                        }
                        encryptBytesToFile(stagedThumb, mediaId.value, key, thumbBytes)
                        thumbCreated = true
                    }
                }
            }

            if (!stagedBlob.renameTo(finalBlob)) {
                stagedBlob.copyTo(finalBlob, overwrite = true)
                stagedBlob.delete()
            }
            if (thumbCreated) {
                if (!stagedThumb.renameTo(finalThumb)) {
                    stagedThumb.copyTo(finalThumb, overwrite = true)
                    stagedThumb.delete()
                }
            } else {
                stagedThumb.delete()
            }

            MediaImportResult.Success(
                ImportedMediaMetadata(
                    id = mediaId,
                    sha256Hex = sha256Hex,
                    mimeType = detectedMime ?: "image/jpeg",
                    byteSize = totalBytes,
                    encryptedFileName = encFileName,
                    thumbnailFileName = if (thumbCreated) thumbFileName else null,
                    width = imgWidth,
                    height = imgHeight,
                ),
            )
        } catch (e: IllegalStateException) {
            stagedBlob.delete()
            stagedThumb.delete()
            MediaImportResult.Failure(ChronicleError.ValidationFailure(e.message ?: "Photograph exceeds limit."))
        } catch (e: IllegalArgumentException) {
            stagedBlob.delete()
            stagedThumb.delete()
            MediaImportResult.Failure(ChronicleError.UnsupportedFormat(e.message ?: "Unsupported image format."))
        } catch (_: Throwable) {
            stagedBlob.delete()
            stagedThumb.delete()
            MediaImportResult.Failure(ChronicleError.CryptographicFailure("Failed to encrypt photograph."))
        }
    }

    fun importRawOriginalBytesForRestore(
        mediaId: ChronicleId,
        expectedSha256Hex: String,
        mimeType: String,
        rawBytes: ByteArray,
    ): ImportedMediaMetadata {
        val actualHash = sha256Hex(rawBytes)
        require(actualHash.equals(expectedSha256Hex, ignoreCase = true)) {
            "Attachment SHA-256 mismatch for ${mediaId.value}"
        }
        require(rawBytes.size.toLong() <= ResourceLimits.MAX_PHOTO_BYTES) {
            "Restored photograph exceeds 50 MiB limit"
        }
        val key = resolveMediaKey()
        val encFileName = "${mediaId.value}.enc"
        val thumbFileName = "${mediaId.value}.thumb.enc"
        val finalBlob = File(blobsDir, encFileName)
        encryptBytesToFile(finalBlob, mediaId.value, key, rawBytes)

        var thumbCreated = false
        var imgWidth: Int? = null
        var imgHeight: Int? = null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
            imgWidth = bounds.outWidth
            imgHeight = bounds.outHeight
            val sample = calculateInSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                ResourceLimits.THUMBNAIL_MAX_DIMENSION_PX,
            )
            val bmp = BitmapFactory.decodeByteArray(
                rawBytes,
                0,
                rawBytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample },
            )
            if (bmp != null) {
                val thumbBytes = ByteArrayOutputStream().use { baos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                    bmp.recycle()
                    baos.toByteArray()
                }
                encryptBytesToFile(File(thumbsDir, thumbFileName), mediaId.value, key, thumbBytes)
                thumbCreated = true
            }
        }

        return ImportedMediaMetadata(
            id = mediaId,
            sha256Hex = actualHash,
            mimeType = mimeType,
            byteSize = rawBytes.size.toLong(),
            encryptedFileName = encFileName,
            thumbnailFileName = if (thumbCreated) thumbFileName else null,
            width = imgWidth,
            height = imgHeight,
        )
    }

    /**
     * Bounded-memory streaming restore for any attachment type (photos, documents, audio).
     * Verifies SHA-256 while re-encrypting under the destination device's DEK_MEDIA.
     */
    fun importRawOriginalFileForRestore(
        mediaId: ChronicleId,
        expectedSha256Hex: String,
        mimeType: String,
        mediaType: String,
        rawFile: File,
        originalFileName: String? = null,
    ): ImportedMediaMetadata {
        if (mediaType == "PHOTOGRAPH" || mediaType == "CHAPTER_COVER") {
            if (rawFile.length() <= 16L * ResourceLimits.MIB) {
                return importRawOriginalBytesForRestore(
                    mediaId = mediaId,
                    expectedSha256Hex = expectedSha256Hex,
                    mimeType = mimeType,
                    rawBytes = rawFile.readBytes(),
                ).copy(originalFileName = originalFileName)
            }
        }
        val key = resolveMediaKey()
        val encFileName = "${mediaId.value}.enc"
        val stagedBlob = File(stagingDir, "${mediaId.value}_restore.tmp")
        val finalBlob = File(blobsDir, encFileName)
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L

        try {
            BufferedInputStream(rawFile.inputStream(), ResourceLimits.STREAM_BUFFER_BYTES).use { input ->
                DataOutputStream(BufferedOutputStream(stagedBlob.outputStream(), ResourceLimits.STREAM_BUFFER_BYTES)).use { out ->
                    out.write(MEDIA_MAGIC)
                    val buffer = ByteArray(ResourceLimits.STREAM_BUFFER_BYTES)
                    var chunkIndex = 0
                    while (true) {
                        val read = readFullyOrEof(input, buffer)
                        if (read <= 0) break
                        totalBytes += read
                        digest.update(buffer, 0, read)
                        writeEncryptedChunk(out, key, mediaId.value, chunkIndex++, false, buffer, 0, read)
                    }
                    writeEncryptedChunk(out, key, mediaId.value, chunkIndex, true, ByteArray(0), 0, 0)
                }
            }
            val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
            require(actualHash.equals(expectedSha256Hex, ignoreCase = true)) {
                "Restored attachment checksum mismatch for ${mediaId.value}"
            }
            if (!stagedBlob.renameTo(finalBlob)) {
                stagedBlob.copyTo(finalBlob, overwrite = true)
                stagedBlob.delete()
            }
            return ImportedMediaMetadata(
                id = mediaId,
                sha256Hex = actualHash,
                mimeType = mimeType,
                byteSize = totalBytes,
                encryptedFileName = encFileName,
                thumbnailFileName = null,
                width = null,
                height = null,
                originalFileName = originalFileName,
            )
        } catch (t: Throwable) {
            stagedBlob.delete()
            throw t
        }
    }

    fun importDocument(
        openInputStream: () -> InputStream?,
        declaredMimeType: String?,
        originalFileName: String?,
    ): MediaImportResult = importStreamedBlob(
        openInputStream = openInputStream,
        maxBytes = ResourceLimits.MAX_DOCUMENT_BYTES,
        emptyErrorMessage = "Selected document is empty.",
        limitErrorMessage = "Document exceeds the 100 MiB per-attachment limit.",
        unsupportedErrorMessage = "Unsupported or unsafe document format.",
        originalFileName = originalFileName,
        sniffAndValidateMime = { head, len ->
            validateDocumentMime(head, len, declaredMimeType, originalFileName)
        },
    )

    fun importAudio(
        openInputStream: () -> InputStream?,
        declaredMimeType: String?,
        originalFileName: String?,
    ): MediaImportResult = importStreamedBlob(
        openInputStream = openInputStream,
        maxBytes = ResourceLimits.MAX_AUDIO_BYTES,
        emptyErrorMessage = "Selected audio file is empty.",
        limitErrorMessage = "Audio file exceeds the 250 MiB per-attachment limit.",
        unsupportedErrorMessage = "Unsupported audio format.",
        originalFileName = originalFileName,
        sniffAndValidateMime = { head, len ->
            validateAudioMime(head, len, declaredMimeType, originalFileName)
        },
    )

    fun createStagingRecordingFile(recordingId: ChronicleId): File =
        File(stagingDir, "rec_${recordingId.value}.m4a.tmp")

    fun findInterruptedStagingRecordings(): List<File> =
        stagingDir.listFiles { f -> f.isFile && f.name.startsWith("rec_") && f.name.endsWith(".m4a.tmp") && f.length() > 0L }
            ?.toList()
            ?: emptyList()

    fun sealStagedRecording(
        recordingId: ChronicleId,
        stagedFile: File,
        originalFileName: String,
    ): MediaImportResult {
        if (!stagedFile.exists() || stagedFile.length() == 0L) {
            stagedFile.delete()
            return MediaImportResult.Failure(ChronicleError.ValidationFailure("Recording is empty."))
        }
        val result = importStreamedBlob(
            openInputStream = { stagedFile.inputStream() },
            maxBytes = ResourceLimits.MAX_AUDIO_BYTES,
            emptyErrorMessage = "Recording is empty.",
            limitErrorMessage = "Recording exceeds the 250 MiB per-attachment limit.",
            unsupportedErrorMessage = "Recorded audio format is invalid.",
            originalFileName = originalFileName,
            fixedMediaId = recordingId,
            sniffAndValidateMime = { head, len ->
                validateAudioMime(head, len, "audio/mp4", originalFileName) ?: "audio/mp4"
            },
        )
        stagedFile.delete()
        return result
    }

    private fun importStreamedBlob(
        openInputStream: () -> InputStream?,
        maxBytes: Long,
        emptyErrorMessage: String,
        limitErrorMessage: String,
        unsupportedErrorMessage: String,
        originalFileName: String?,
        fixedMediaId: ChronicleId = ChronicleId.random(),
        sniffAndValidateMime: (ByteArray, Int) -> String?,
    ): MediaImportResult {
        val mediaId = fixedMediaId
        val encFileName = "${mediaId.value}.enc"
        val stagedBlob = File(stagingDir, "${mediaId.value}.tmp")
        val finalBlob = File(blobsDir, encFileName)

        return try {
            val stream = openInputStream()
                ?: return MediaImportResult.Failure(ChronicleError.StorageUnavailable("Unable to read selected file."))

            val key = resolveMediaKey()
            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            var detectedMime: String? = null

            stream.use { input ->
                DataOutputStream(BufferedOutputStream(stagedBlob.outputStream(), ResourceLimits.STREAM_BUFFER_BYTES)).use { out ->
                    out.write(MEDIA_MAGIC)
                    val buffer = ByteArray(ResourceLimits.STREAM_BUFFER_BYTES)
                    var chunkIndex = 0
                    while (true) {
                        val read = readFullyOrEof(input, buffer)
                        if (read <= 0) break
                        if (chunkIndex == 0) {
                            detectedMime = sniffAndValidateMime(buffer, read)
                                ?: throw IllegalArgumentException(unsupportedErrorMessage)
                        }
                        totalBytes += read
                        if (totalBytes > maxBytes) {
                            throw IllegalStateException(limitErrorMessage)
                        }
                        digest.update(buffer, 0, read)
                        writeEncryptedChunk(out, key, mediaId.value, chunkIndex++, false, buffer, 0, read)
                    }
                    if (totalBytes == 0L) {
                        throw IllegalArgumentException(emptyErrorMessage)
                    }
                    writeEncryptedChunk(out, key, mediaId.value, chunkIndex, true, ByteArray(0), 0, 0)
                }
            }

            val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (!stagedBlob.renameTo(finalBlob)) {
                stagedBlob.copyTo(finalBlob, overwrite = true)
                stagedBlob.delete()
            }

            MediaImportResult.Success(
                ImportedMediaMetadata(
                    id = mediaId,
                    sha256Hex = sha256Hex,
                    mimeType = detectedMime ?: "application/octet-stream",
                    byteSize = totalBytes,
                    encryptedFileName = encFileName,
                    thumbnailFileName = null,
                    width = null,
                    height = null,
                    originalFileName = originalFileName,
                ),
            )
        } catch (e: IllegalStateException) {
            stagedBlob.delete()
            MediaImportResult.Failure(ChronicleError.ValidationFailure(e.message ?: limitErrorMessage))
        } catch (e: IllegalArgumentException) {
            stagedBlob.delete()
            MediaImportResult.Failure(ChronicleError.UnsupportedFormat(e.message ?: unsupportedErrorMessage))
        } catch (_: Throwable) {
            stagedBlob.delete()
            MediaImportResult.Failure(ChronicleError.CryptographicFailure("Failed to encrypt attachment."))
        }
    }

    fun readDecryptedOriginalBytes(
        attachmentId: String,
        encryptedFileName: String,
        maxBytes: Long = 16L * ResourceLimits.MIB,
    ): ByteArray? {
        val file = File(blobsDir, encryptedFileName)
        if (!file.exists()) return null
        return try {
            val baos = ByteArrayOutputStream()
            val boundedOut = object : OutputStream() {
                var written = 0L
                override fun write(b: Int) {
                    if (++written > maxBytes) throw IllegalStateException("Exceeds memory bound")
                    baos.write(b)
                }

                override fun write(b: ByteArray, off: Int, len: Int) {
                    written += len
                    if (written > maxBytes) throw IllegalStateException("Exceeds memory bound")
                    baos.write(b, off, len)
                }
            }
            val ok = readDecryptedOriginalToStream(attachmentId, encryptedFileName, boundedOut)
            if (ok) baos.toByteArray() else null
        } catch (_: Throwable) {
            null
        }
    }

    fun exportDecryptedToFile(
        attachmentId: String,
        encryptedFileName: String,
        targetFile: File,
    ): Boolean {
        val blob = File(blobsDir, encryptedFileName)
        if (!blob.exists()) return false
        return try {
            targetFile.parentFile?.mkdirs()
            BufferedOutputStream(targetFile.outputStream(), ResourceLimits.STREAM_BUFFER_BYTES).use { out ->
                readDecryptedOriginalToStream(attachmentId, encryptedFileName, out)
            }
        } catch (_: Throwable) {
            targetFile.delete()
            false
        }
    }

    fun createControlledTempFile(prefix: String, suffix: String): File =
        File(stagingDir, "${prefix}_${ChronicleId.random().value}$suffix")

    fun openChunkedReader(
        attachmentId: String,
        encryptedFileName: String,
        totalPlaintextBytes: Long,
    ): ChunkedMediaReader? {
        val blob = File(blobsDir, encryptedFileName)
        if (!blob.exists()) return null
        return ChunkedMediaReader.open(blob, attachmentId, resolveMediaKey(), totalPlaintextBytes)
    }

    fun readDecryptedOriginalToStream(
        attachmentId: String,
        encryptedFileName: String,
        out: OutputStream,
    ): Boolean {
        val file = File(blobsDir, encryptedFileName)
        if (!file.exists()) return false
        val key = resolveMediaKey()
        decryptBlobToStream(file, attachmentId, key, out)
        return true
    }

    fun readDecryptedThumbnailBytes(
        attachmentId: String,
        thumbnailFileName: String?,
        fallbackEncryptedFileName: String,
    ): ByteArray? {
        val key = resolveMediaKey()
        if (thumbnailFileName != null) {
            val thumbFile = File(thumbsDir, thumbnailFileName)
            if (thumbFile.exists()) {
                return runCatching { decryptBlobToBytes(thumbFile, attachmentId, key) }.getOrNull()
            }
        }
        val blobFile = File(blobsDir, fallbackEncryptedFileName)
        if (!blobFile.exists()) return null
        return runCatching { decryptBlobToBytes(blobFile, attachmentId, key) }.getOrNull()
    }

    fun deleteFiles(encryptedFileName: String, thumbnailFileName: String?) {
        File(blobsDir, encryptedFileName).delete()
        if (thumbnailFileName != null) {
            File(thumbsDir, thumbnailFileName).delete()
        }
    }

    fun cleanupStaleStaging() {
        stagingDir.listFiles()?.forEach { it.delete() }
    }

    private fun encryptBytesToFile(file: File, mediaId: String, key: SecretKeySpec, plain: ByteArray) {
        DataOutputStream(file.outputStream().buffered()).use { out ->
            out.write(MEDIA_MAGIC)
            var offset = 0
            var chunkIndex = 0
            while (offset < plain.size) {
                val len = minOf(ResourceLimits.STREAM_BUFFER_BYTES, plain.size - offset)
                writeEncryptedChunk(out, key, mediaId, chunkIndex++, false, plain, offset, len)
                offset += len
            }
            writeEncryptedChunk(out, key, mediaId, chunkIndex, true, ByteArray(0), 0, 0)
        }
    }

    private fun decryptBlobToBytes(file: File, mediaId: String, key: SecretKeySpec): ByteArray {
        val baos = ByteArrayOutputStream()
        decryptBlobToStream(file, mediaId, key, baos)
        return baos.toByteArray()
    }

    private fun decryptBlobToStream(
        file: File,
        mediaId: String,
        key: SecretKeySpec,
        out: OutputStream,
    ) {
        DataInputStream(file.inputStream().buffered()).use { input ->
            val magic = ByteArray(4)
            input.readFully(magic)
            require(magic.contentEquals(MEDIA_MAGIC)) { "Invalid encrypted media header" }

            var expectedChunk = 0
            var sawFinal = false
            while (!sawFinal) {
                val chunkIndex = input.readInt()
                require(chunkIndex == expectedChunk) { "Media chunk order mismatch" }
                val isFinal = input.readBoolean()
                val ivLen = input.readInt()
                require(ivLen == 12) { "Invalid IV length" }
                val iv = ByteArray(ivLen).also { input.readFully(it) }
                val cipherLen = input.readInt()
                require(cipherLen in 16..(ResourceLimits.STREAM_BUFFER_BYTES + 32)) { "Invalid chunk length" }
                val ciphertext = ByteArray(cipherLen).also { input.readFully(it) }

                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                cipher.updateAAD(buildChunkAad(mediaId, chunkIndex, isFinal))
                val plain = cipher.doFinal(ciphertext)
                if (plain.isNotEmpty()) {
                    out.write(plain)
                }
                sawFinal = isFinal
                expectedChunk++
            }
        }
    }

    private fun writeEncryptedChunk(
        out: DataOutputStream,
        key: SecretKeySpec,
        mediaId: String,
        chunkIndex: Int,
        isFinal: Boolean,
        plain: ByteArray,
        offset: Int,
        len: Int,
    ) {
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(buildChunkAad(mediaId, chunkIndex, isFinal))
        val ciphertext = cipher.doFinal(plain, offset, len)

        out.writeInt(chunkIndex)
        out.writeBoolean(isFinal)
        out.writeInt(iv.size)
        out.write(iv)
        out.writeInt(ciphertext.size)
        out.write(ciphertext)
    }

    private fun buildChunkAad(mediaId: String, chunkIndex: Int, isFinal: Boolean): ByteArray {
        val idBytes = mediaId.encodeToByteArray()
        return ByteBuffer.allocate(idBytes.size + 5)
            .put(idBytes)
            .putInt(chunkIndex)
            .put(if (isFinal) 1.toByte() else 0.toByte())
            .array()
    }

    private fun readFullyOrEof(stream: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = stream.read(buffer, total, buffer.size - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    private fun validateDocumentMime(
        buf: ByteArray,
        len: Int,
        declaredMime: String?,
        fileName: String?,
    ): String? {
        // Reject native executables / Android binaries regardless of declared MIME
        if (len >= 4 && buf[0] == 0x7F.toByte() && buf[1] == 'E'.code.toByte() && buf[2] == 'L'.code.toByte() && buf[3] == 'F'.code.toByte()) return null
        if (len >= 2 && buf[0] == 'M'.code.toByte() && buf[1] == 'Z'.code.toByte()) return null
        if (len >= 4 && buf[0] == 'd'.code.toByte() && buf[1] == 'e'.code.toByte() && buf[2] == 'x'.code.toByte() && buf[3] == '\n'.code.toByte()) return null

        val ext = fileName?.substringAfterLast('.', "")?.lowercase()
        if (ext in setOf("apk", "dex", "so", "exe", "bat", "cmd", "sh", "msi", "dll", "jar")) return null

        if (len >= 5 && buf[0] == '%'.code.toByte() && buf[1] == 'P'.code.toByte() && buf[2] == 'D'.code.toByte() && buf[3] == 'F'.code.toByte() && buf[4] == '-'.code.toByte()) {
            return "application/pdf"
        }
        val isZip = len >= 4 && buf[0] == 'P'.code.toByte() && buf[1] == 'K'.code.toByte() && buf[2] == 3.toByte() && buf[3] == 4.toByte()
        if (isZip) {
            return when (ext) {
                "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                "odt" -> "application/vnd.oasis.opendocument.text"
                "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
                "odp" -> "application/vnd.oasis.opendocument.presentation"
                else -> declaredMime?.takeIf {
                    it.startsWith("application/vnd.openxmlformats-officedocument.") ||
                        it.startsWith("application/vnd.oasis.opendocument.")
                }
            }
        }
        val isOle = len >= 4 && buf[0] == 0xD0.toByte() && buf[1] == 0xCF.toByte() && buf[2] == 0x11.toByte() && buf[3] == 0xE0.toByte()
        if (isOle) {
            return when (ext) {
                "doc" -> "application/msword"
                "xls" -> "application/vnd.ms-excel"
                "ppt" -> "application/vnd.ms-powerpoint"
                else -> declaredMime?.takeIf { it in setOf("application/msword", "application/vnd.ms-excel", "application/vnd.ms-powerpoint") }
            }
        }
        if (len >= 5 && buf[0] == '{'.code.toByte() && buf[1] == '\\'.code.toByte() && buf[2] == 'r'.code.toByte() && buf[3] == 't'.code.toByte() && buf[4] == 'f'.code.toByte()) {
            return "application/rtf"
        }
        val safeTextMimes = setOf("text/plain", "text/markdown", "text/csv", "text/rtf", "application/rtf")
        val safeTextExts = setOf("txt", "md", "markdown", "csv", "log", "rtf")
        if (declaredMime in safeTextMimes || ext in safeTextExts) {
            val looksBinary = (0 until minOf(len, 512)).any { idx -> buf[idx] == 0.toByte() }
            if (!looksBinary) {
                return when (ext) {
                    "md", "markdown" -> "text/markdown"
                    "csv" -> "text/csv"
                    "rtf" -> "application/rtf"
                    else -> declaredMime?.takeIf { it in safeTextMimes } ?: "text/plain"
                }
            }
        }
        return null
    }

    private fun validateAudioMime(
        buf: ByteArray,
        len: Int,
        declaredMime: String?,
        fileName: String?,
    ): String? {
        if (len >= 12 && buf[4] == 'f'.code.toByte() && buf[5] == 't'.code.toByte() && buf[6] == 'y'.code.toByte() && buf[7] == 'p'.code.toByte()) {
            return "audio/mp4"
        }
        if (len >= 12 && buf[0] == 'R'.code.toByte() && buf[1] == 'I'.code.toByte() && buf[2] == 'F'.code.toByte() && buf[3] == 'F'.code.toByte() &&
            buf[8] == 'W'.code.toByte() && buf[9] == 'A'.code.toByte() && buf[10] == 'V'.code.toByte() && buf[11] == 'E'.code.toByte()
        ) {
            return "audio/wav"
        }
        if (len >= 4 && buf[0] == 'O'.code.toByte() && buf[1] == 'g'.code.toByte() && buf[2] == 'g'.code.toByte() && buf[3] == 'S'.code.toByte()) {
            return "audio/ogg"
        }
        if (len >= 4 && buf[0] == 'f'.code.toByte() && buf[1] == 'L'.code.toByte() && buf[2] == 'a'.code.toByte() && buf[3] == 'C'.code.toByte()) {
            return "audio/flac"
        }
        if (len >= 3 && buf[0] == 'I'.code.toByte() && buf[1] == 'D'.code.toByte() && buf[2] == '3'.code.toByte()) {
            return "audio/mpeg"
        }
        if (len >= 2 && buf[0] == 0xFF.toByte() && ((buf[1].toInt() and 0xF0) == 0xF0)) {
            return if ((buf[1].toInt() and 0x06) == 0) "audio/aac" else "audio/mpeg"
        }
        val ext = fileName?.substringAfterLast('.', "")?.lowercase()
        if (declaredMime?.startsWith("audio/") == true && ext in setOf("m4a", "mp4", "aac", "wav", "ogg", "oga", "opus", "flac", "mp3", "3gp")) {
            return declaredMime
        }
        return null
    }

    private fun sniffImageMime(buf: ByteArray, len: Int): String? {
        if (len >= 3 && buf[0] == 0xFF.toByte() && buf[1] == 0xD8.toByte() && buf[2] == 0xFF.toByte()) {
            return "image/jpeg"
        }
        if (len >= 8 && buf[0] == 0x89.toByte() && buf[1] == 0x50.toByte() && buf[2] == 0x4E.toByte() && buf[3] == 0x47.toByte()) {
            return "image/png"
        }
        if (len >= 12 && buf[0] == 'R'.code.toByte() && buf[1] == 'I'.code.toByte() && buf[8] == 'W'.code.toByte() && buf[9] == 'E'.code.toByte()) {
            return "image/webp"
        }
        if (len >= 6 && buf[0] == 'G'.code.toByte() && buf[1] == 'I'.code.toByte() && buf[2] == 'F'.code.toByte()) {
            return "image/gif"
        }
        return null
    }

    private fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        while ((width / sample) > maxDim || (height / sample) > maxDim) {
            sample *= 2
        }
        return sample
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    companion object {
        private val MEDIA_MAGIC = byteArrayOf('C'.code.toByte(), 'M'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte())

        fun create(context: Context): ManagedMediaStore {
            val root = File(context.filesDir, "media")
            val keyFile = File(File(context.filesDir, "security"), "media_key.wrapped")
            return ManagedMediaStore(
                mediaRootDir = root,
                wrappingBackend = AndroidKeystoreWrappingBackend("chronicle_media_kek_v1"),
                keyStorage = FileWrappedKeyStorage(keyFile),
            )
        }
    }
}

/**
 * Random-access chunked AES-256-GCM reader for Media3 playback without writing plaintext audio to disk.
 */
class ChunkedMediaReader private constructor(
    private val raf: java.io.RandomAccessFile,
    private val mediaId: String,
    private val key: SecretKeySpec,
    private val chunkFileOffsets: LongArray,
    val totalPlaintextBytes: Long,
) : java.io.Closeable {

    private var cachedChunkIndex = -1
    private var cachedPlain: ByteArray = ByteArray(0)

    @Synchronized
    fun readAt(position: Long, target: ByteArray, offset: Int, length: Int): Int {
        if (position >= totalPlaintextBytes) return -1
        if (length == 0) return 0
        val chunkIdx = (position / ResourceLimits.STREAM_BUFFER_BYTES).toInt()
        if (chunkIdx >= chunkFileOffsets.size) return -1

        if (cachedChunkIndex != chunkIdx) {
            raf.seek(chunkFileOffsets[chunkIdx])
            val readIdx = raf.readInt()
            require(readIdx == chunkIdx) { "Chunk index mismatch during seek." }
            val isFinal = raf.readBoolean()
            val ivLen = raf.readInt()
            val iv = ByteArray(ivLen).also { raf.readFully(it) }
            val ctLen = raf.readInt()
            val ct = ByteArray(ctLen).also { raf.readFully(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            val idBytes = mediaId.encodeToByteArray()
            val aad = ByteBuffer.allocate(idBytes.size + 5)
                .put(idBytes)
                .putInt(readIdx)
                .put(if (isFinal) 1.toByte() else 0.toByte())
                .array()
            cipher.updateAAD(aad)
            cachedPlain = cipher.doFinal(ct)
            cachedChunkIndex = chunkIdx
        }

        val inChunkOffset = (position % ResourceLimits.STREAM_BUFFER_BYTES).toInt()
        val available = cachedPlain.size - inChunkOffset
        if (available <= 0) return -1
        val toCopy = minOf(length, available)
        System.arraycopy(cachedPlain, inChunkOffset, target, offset, toCopy)
        return toCopy
    }

    @Synchronized
    override fun close() {
        cachedPlain = ByteArray(0)
        cachedChunkIndex = -1
        raf.close()
    }

    companion object {
        fun open(
            blob: File,
            mediaId: String,
            key: SecretKeySpec,
            totalPlaintextBytes: Long,
        ): ChunkedMediaReader? {
            return try {
                val raf = java.io.RandomAccessFile(blob, "r")
                val magic = ByteArray(4)
                raf.readFully(magic)
                require(magic.contentEquals(byteArrayOf('C'.code.toByte(), 'M'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte())))
                val offsets = ArrayList<Long>()
                while (raf.filePointer < raf.length()) {
                    val pos = raf.filePointer
                    raf.readInt() // chunkIndex
                    val isFinal = raf.readBoolean()
                    val ivLen = raf.readInt()
                    raf.seek(raf.filePointer + ivLen)
                    val ctLen = raf.readInt()
                    if (!isFinal) {
                        offsets.add(pos)
                    }
                    raf.seek(raf.filePointer + ctLen)
                    if (isFinal) break
                }
                ChunkedMediaReader(raf, mediaId, key, offsets.toLongArray(), totalPlaintextBytes)
            } catch (_: Throwable) {
                null
            }
        }
    }
}
