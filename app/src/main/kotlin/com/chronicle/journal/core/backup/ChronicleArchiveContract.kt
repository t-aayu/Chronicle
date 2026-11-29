package com.chronicle.journal.core.backup

import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ResourceLimits
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Phase 0 contract and cryptographic feasibility spike for `.chronicle` portable backups.
 * Uses PBKDF2WithHmacSHA256 + AES-256-GCM with authenticated header AAD.
 *
 * NOTE: This in-memory spike validates cryptographic & path/limit contracts only.
 * Production multi-gigabyte streaming encryption belongs to Phase 6B (and basic Phase 1 recovery).
 */
@Serializable
data class ChronicleManifest(
    val formatVersion: Int = CURRENT_FORMAT_VERSION,
    val minimumReaderVersion: Int = CURRENT_FORMAT_VERSION,
    val archiveUuid: String,
    val appVersionName: String,
    val appVersionCode: Int,
    val createdAtUtc: String,
    val entityCounts: Map<String, Int>,
    val attachmentCount: Int,
    val logicalUncompressedBytes: Long,
    val checksumAlgorithm: String = "SHA-256",
    val encryptionFormat: String = "PBKDF2-HMAC-SHA256+AES-256-GCM",
) {
    companion object {
        const val CURRENT_FORMAT_VERSION: Int = 1
    }
}

object ChronicleArchiveSpike {
    private val magic = byteArrayOf('C'.code.toByte(), 'H'.code.toByte(), 'R'.code.toByte(), '1'.code.toByte())
    private const val FORMAT_VERSION: Short = 1
    private const val KDF_PBKDF2_SHA256: Byte = 1
    private const val CIPHER_AES_256_GCM: Byte = 1
    private const val SALT_BYTES = 32
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val DEFAULT_ITERATIONS = 210_000

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = false
    }

    fun isSafeArchiveEntryPath(entryName: String): Boolean {
        if (entryName.isBlank()) return false
        if (entryName.startsWith("/") || entryName.startsWith("\\")) return false
        if (entryName.contains("..") || entryName.contains("\\")) return false
        if (entryName.contains(':') || entryName.any { it.code < 32 }) return false
        val segments = entryName.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return false
        return true
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun encryptArchive(
        manifest: ChronicleManifest,
        entries: Map<String, ByteArray>,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        profile: ResourceLimits.ArchiveResourceProfile = ResourceLimits.ArchiveResourceProfile(),
    ): ByteArray {
        require(password.isNotEmpty()) { "Backup password must not be empty" }
        require(ChronicleId.isValidUuid(manifest.archiveUuid)) { "Invalid archive UUID" }

        var totalBytes = 0L
        for ((path, content) in entries) {
            require(isSafeArchiveEntryPath(path)) { "Unsafe archive path: $path" }
            totalBytes = ResourceLimits.checkedAdd(totalBytes, content.size.toLong())
        }
        val limitCheck = ResourceLimits.validateArchiveLimits(
            expandedBytes = totalBytes,
            fileCount = entries.size + 1, // +1 for manifest.json
            profile = profile,
        )
        require(limitCheck is ResourceLimits.ValidationResult.Valid) {
            (limitCheck as ResourceLimits.ValidationResult.Invalid).reason
        }

        val zipBytes = ByteArrayOutputStream().use { baos ->
            ZipOutputStream(baos).use { zos ->
                val manifestBytes = json.encodeToString(manifest).encodeToByteArray()
                writeZipEntry(zos, "manifest.json", manifestBytes)
                for ((path, content) in entries) {
                    writeZipEntry(zos, path, content)
                }
            }
            baos.toByteArray()
        }

        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }

        val header = buildHeader(iterations, salt, iv)
        val key = deriveAesKey(password, salt, iterations)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(header)
        val ciphertext = cipher.doFinal(zipBytes)

        return ByteArray(header.size + ciphertext.size).apply {
            System.arraycopy(header, 0, this, 0, header.size)
            System.arraycopy(ciphertext, 0, this, header.size, ciphertext.size)
        }
    }

    fun decryptArchive(
        encryptedArchive: ByteArray,
        password: CharArray,
        profile: ResourceLimits.ArchiveResourceProfile = ResourceLimits.ArchiveResourceProfile(),
    ): Pair<ChronicleManifest, Map<String, ByteArray>> {
        val headerSize = 4 + 2 + 1 + 4 + SALT_BYTES + 1 + IV_BYTES
        require(encryptedArchive.size > headerSize) { "Archive truncated or malformed" }

        val buffer = ByteBuffer.wrap(encryptedArchive)
        val fileMagic = ByteArray(4).also { buffer.get(it) }
        require(fileMagic.contentEquals(magic)) { "Unsupported archive magic header" }

        val version = buffer.short
        require(version == FORMAT_VERSION) { "Unsupported archive format version: $version" }

        val kdfId = buffer.get()
        require(kdfId == KDF_PBKDF2_SHA256) { "Unsupported KDF: $kdfId" }

        val iterations = buffer.int
        require(iterations >= 100_000) { "Insecure KDF iteration count: $iterations" }

        val salt = ByteArray(SALT_BYTES).also { buffer.get(it) }
        val cipherId = buffer.get()
        require(cipherId == CIPHER_AES_256_GCM) { "Unsupported cipher: $cipherId" }

        val iv = ByteArray(IV_BYTES).also { buffer.get(it) }

        val header = encryptedArchive.copyOfRange(0, headerSize)
        val ciphertext = encryptedArchive.copyOfRange(headerSize, encryptedArchive.size)

        val key = deriveAesKey(password, salt, iterations)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(header)
        val zipBytes = cipher.doFinal(ciphertext)

        var manifest: ChronicleManifest? = null
        val files = linkedMapOf<String, ByteArray>()
        var expandedBytes = 0L
        var entryCount = 0

        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                require(!entry.isDirectory) { "Unexpected directory entry in archive: ${entry.name}" }
                require(isSafeArchiveEntryPath(entry.name)) { "Unsafe path in archive: ${entry.name}" }
                require(!files.containsKey(entry.name)) { "Duplicate entry in archive: ${entry.name}" }

                entryCount++
                val bytes = zis.readBytes()
                expandedBytes = ResourceLimits.checkedAdd(expandedBytes, bytes.size.toLong())

                val limitCheck = ResourceLimits.validateArchiveLimits(expandedBytes, entryCount, profile)
                require(limitCheck is ResourceLimits.ValidationResult.Valid) {
                    (limitCheck as ResourceLimits.ValidationResult.Invalid).reason
                }

                if (entry.name == "manifest.json") {
                    manifest = json.decodeFromString<ChronicleManifest>(bytes.decodeToString())
                } else {
                    files[entry.name] = bytes
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        val parsedManifest = requireNotNull(manifest) { "Missing manifest.json in archive" }
        return parsedManifest to files
    }

    private fun buildHeader(iterations: Int, salt: ByteArray, iv: ByteArray): ByteArray {
        val headerSize = 4 + 2 + 1 + 4 + SALT_BYTES + 1 + IV_BYTES
        return ByteBuffer.allocate(headerSize)
            .put(magic)
            .putShort(FORMAT_VERSION)
            .put(KDF_PBKDF2_SHA256)
            .putInt(iterations)
            .put(salt)
            .put(CIPHER_AES_256_GCM)
            .put(iv)
            .array()
    }

    private fun deriveAesKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(password, salt, iterations, 256)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, data: ByteArray) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(data)
        zos.closeEntry()
    }
}
