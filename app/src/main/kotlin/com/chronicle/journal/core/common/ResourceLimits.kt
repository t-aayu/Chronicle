package com.chronicle.journal.core.common

/**
 * Centralised resource limits using binary IEC units (KiB, MiB, GiB) and checked 64-bit arithmetic.
 * Reflects owner-approved decisions OD-001, OD-002, OD-004, OD-005, and OD-010.
 */
object ResourceLimits {
    const val KIB: Long = 1_024L
    const val MIB: Long = 1_024L * KIB
    const val GIB: Long = 1_024L * MIB

    // OD-001: Per-attachment maximum sizes (never interpreted as per-entry combined limit)
    const val MAX_PHOTO_BYTES: Long = 50L * MIB
    const val MAX_DOCUMENT_BYTES: Long = 100L * MIB
    const val MAX_AUDIO_BYTES: Long = 250L * MIB

    // Entry & media count limits
    const val MAX_ENTRY_BODY_BYTES: Long = 2L * MIB
    const val MAX_ATTACHMENTS_PER_ENTRY: Int = 50

    // OD-002: Archive limits — Default mode vs. Controlled Advanced mode
    const val DEFAULT_MAX_ARCHIVE_BYTES: Long = 16L * GIB
    const val DEFAULT_MAX_ARCHIVE_FILE_COUNT: Int = 100_000
    const val ADVANCED_MAX_ARCHIVE_BYTES: Long = 128L * GIB
    const val ADVANCED_MAX_ARCHIVE_FILE_COUNT: Int = 500_000

    // Compression-ratio scrutiny warning thresholds (warning triggers, not unconditional proof)
    const val TEXT_COMPRESSION_WARNING_RATIO: Int = 100
    const val MEDIA_COMPRESSION_WARNING_RATIO: Int = 10

    // Streaming & concurrency
    const val STREAM_BUFFER_BYTES: Int = 64 * 1_024
    const val MAX_CONCURRENT_FILE_OPS: Int = 2
    const val THUMBNAIL_MAX_DIMENSION_PX: Int = 512
    const val TEMP_FILE_LIFETIME_HOURS: Long = 24L

    // OD-010: Soft AI model storage budget
    const val AI_MODEL_SOFT_CAP_BYTES: Long = 4L * GIB

    enum class AttachmentCategory(val maxBytes: Long) {
        PHOTO(MAX_PHOTO_BYTES),
        DOCUMENT(MAX_DOCUMENT_BYTES),
        AUDIO(MAX_AUDIO_BYTES),
    }

    data class ArchiveResourceProfile(
        val advancedModeAuthorized: Boolean = false,
    ) {
        val maxExpandedBytes: Long =
            if (advancedModeAuthorized) ADVANCED_MAX_ARCHIVE_BYTES else DEFAULT_MAX_ARCHIVE_BYTES

        val maxFileCount: Int =
            if (advancedModeAuthorized) ADVANCED_MAX_ARCHIVE_FILE_COUNT else DEFAULT_MAX_ARCHIVE_FILE_COUNT
    }

    sealed interface ValidationResult {
        data object Valid : ValidationResult
        data class Invalid(val reason: String) : ValidationResult
    }

    fun checkedAdd(a: Long, b: Long): Long = Math.addExact(a, b)

    fun checkedMultiply(a: Long, b: Long): Long = Math.multiplyExact(a, b)

    fun validateAttachmentStreamedBytes(
        category: AttachmentCategory,
        actualStreamedBytes: Long,
    ): ValidationResult {
        if (actualStreamedBytes < 0L) {
            return ValidationResult.Invalid("Attachment byte count cannot be negative.")
        }
        if (actualStreamedBytes > category.maxBytes) {
            return ValidationResult.Invalid(
                "Attachment exceeds the ${category.maxBytes / MIB} MiB limit for ${category.name.lowercase()}.",
            )
        }
        return ValidationResult.Valid
    }

    fun validateArchiveLimits(
        expandedBytes: Long,
        fileCount: Int,
        profile: ArchiveResourceProfile = ArchiveResourceProfile(),
    ): ValidationResult {
        if (expandedBytes < 0L || fileCount < 0) {
            return ValidationResult.Invalid("Archive size and file count must be non-negative.")
        }
        if (expandedBytes > ADVANCED_MAX_ARCHIVE_BYTES) {
            return ValidationResult.Invalid("Archive exceeds the absolute 128 GiB expanded size ceiling.")
        }
        if (fileCount > ADVANCED_MAX_ARCHIVE_FILE_COUNT) {
            return ValidationResult.Invalid("Archive exceeds the absolute 500,000 file-count ceiling.")
        }
        if (expandedBytes > profile.maxExpandedBytes) {
            return ValidationResult.Invalid(
                "Archive exceeds the 16 GiB default limit and requires explicit advanced-mode authorisation.",
            )
        }
        if (fileCount > profile.maxFileCount) {
            return ValidationResult.Invalid(
                "Archive exceeds the 100,000 default file-count limit and requires explicit advanced-mode authorisation.",
            )
        }
        return ValidationResult.Valid
    }

    /**
     * Computes required free space with 2x staging overhead plus a 32 MiB safety margin.
     */
    fun requiredStagingBytes(payloadBytes: Long): Long {
        require(payloadBytes >= 0L) { "Payload bytes must be non-negative" }
        val doubled = checkedMultiply(payloadBytes, 2L)
        return checkedAdd(doubled, 32L * MIB)
    }

    fun hasSufficientStorage(availableBytes: Long, requiredBytes: Long): Boolean {
        if (availableBytes < 0L || requiredBytes < 0L) return false
        return availableBytes >= requiredBytes
    }

    fun triggersCompressionWarning(
        compressedBytes: Long,
        expandedBytes: Long,
        warningRatio: Int,
    ): Boolean {
        if (compressedBytes <= 0L || expandedBytes < 0L || warningRatio <= 0) return true
        val threshold = runCatching { checkedMultiply(compressedBytes, warningRatio.toLong()) }
            .getOrElse { return true }
        return expandedBytes > threshold
    }

    fun exceedsAiModelSoftCap(currentUsedBytes: Long, additionalBytes: Long): Boolean {
        require(currentUsedBytes >= 0L && additionalBytes >= 0L) { "Byte counts must be non-negative" }
        val projected = runCatching { checkedAdd(currentUsedBytes, additionalBytes) }
            .getOrElse { return true }
        return projected > AI_MODEL_SOFT_CAP_BYTES
    }
}
