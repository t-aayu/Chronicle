package com.chronicle.journal.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourceLimitsTest {
    @Test
    fun binaryUnits_matchExactIecPowersOfTwo() {
        assertEquals(1_024L, ResourceLimits.KIB)
        assertEquals(1_048_576L, ResourceLimits.MIB)
        assertEquals(1_073_741_824L, ResourceLimits.GIB)
        assertEquals(50L * 1_048_576L, ResourceLimits.MAX_PHOTO_BYTES)
        assertEquals(100L * 1_048_576L, ResourceLimits.MAX_DOCUMENT_BYTES)
        assertEquals(250L * 1_048_576L, ResourceLimits.MAX_AUDIO_BYTES)
        assertEquals(16L * 1_073_741_824L, ResourceLimits.DEFAULT_MAX_ARCHIVE_BYTES)
        assertEquals(128L * 1_073_741_824L, ResourceLimits.ADVANCED_MAX_ARCHIVE_BYTES)
        assertEquals(100_000, ResourceLimits.DEFAULT_MAX_ARCHIVE_FILE_COUNT)
        assertEquals(500_000, ResourceLimits.ADVANCED_MAX_ARCHIVE_FILE_COUNT)
        assertEquals(4L * 1_073_741_824L, ResourceLimits.AI_MODEL_SOFT_CAP_BYTES)
    }

    @Test
    fun attachmentLimits_acceptExactLimitAndRejectOneByteOverOrNegative() {
        for (category in ResourceLimits.AttachmentCategory.entries) {
            assertTrue(
                ResourceLimits.validateAttachmentStreamedBytes(category, category.maxBytes)
                    is ResourceLimits.ValidationResult.Valid,
            )
            assertTrue(
                ResourceLimits.validateAttachmentStreamedBytes(category, category.maxBytes + 1L)
                    is ResourceLimits.ValidationResult.Invalid,
            )
            assertTrue(
                ResourceLimits.validateAttachmentStreamedBytes(category, -1L)
                    is ResourceLimits.ValidationResult.Invalid,
            )
        }
    }

    @Test
    fun archiveLimits_enforceDefaultAndAuthorizedAdvancedMode() {
        val defaultProfile = ResourceLimits.ArchiveResourceProfile(advancedModeAuthorized = false)
        val advancedProfile = ResourceLimits.ArchiveResourceProfile(advancedModeAuthorized = true)

        // Exact default limits pass
        assertTrue(
            ResourceLimits.validateArchiveLimits(
                16L * ResourceLimits.GIB,
                100_000,
                defaultProfile,
            ) is ResourceLimits.ValidationResult.Valid,
        )

        // Over 16 GiB or over 100k files rejected without explicit advanced authorization
        assertTrue(
            ResourceLimits.validateArchiveLimits(
                16L * ResourceLimits.GIB + 1L,
                100_000,
                defaultProfile,
            ) is ResourceLimits.ValidationResult.Invalid,
        )
        assertTrue(
            ResourceLimits.validateArchiveLimits(
                16L * ResourceLimits.GIB,
                100_001,
                defaultProfile,
            ) is ResourceLimits.ValidationResult.Invalid,
        )

        // Authorized advanced mode allows up to 128 GiB and 500,000 files
        assertTrue(
            ResourceLimits.validateArchiveLimits(
                128L * ResourceLimits.GIB,
                500_000,
                advancedProfile,
            ) is ResourceLimits.ValidationResult.Valid,
        )

        // Absolute ceiling rejection even in advanced mode
        assertTrue(
            ResourceLimits.validateArchiveLimits(
                128L * ResourceLimits.GIB + 1L,
                500_000,
                advancedProfile,
            ) is ResourceLimits.ValidationResult.Invalid,
        )
        assertTrue(
            ResourceLimits.validateArchiveLimits(
                128L * ResourceLimits.GIB,
                500_001,
                advancedProfile,
            ) is ResourceLimits.ValidationResult.Invalid,
        )
        assertTrue(
            ResourceLimits.validateArchiveLimits(-1L, 1, advancedProfile)
                is ResourceLimits.ValidationResult.Invalid,
        )
    }

    @Test(expected = ArithmeticException::class)
    fun checkedArithmetic_throwsOnOverflow() {
        ResourceLimits.checkedAdd(Long.MAX_VALUE, 1L)
    }

    @Test(expected = ArithmeticException::class)
    fun checkedMultiply_throwsOnOverflow() {
        ResourceLimits.checkedMultiply(Long.MAX_VALUE, 2L)
    }

    @Test
    fun storagePreflight_compressionWarnings_andAiSoftCap_workSafely() {
        val required = ResourceLimits.requiredStagingBytes(10L * ResourceLimits.MIB)
        assertEquals(52L * ResourceLimits.MIB, required)
        assertTrue(ResourceLimits.hasSufficientStorage(required, required))
        assertFalse(ResourceLimits.hasSufficientStorage(required - 1L, required))

        assertFalse(ResourceLimits.triggersCompressionWarning(1_000L, 100_000L, ResourceLimits.TEXT_COMPRESSION_WARNING_RATIO))
        assertTrue(ResourceLimits.triggersCompressionWarning(1_000L, 100_001L, ResourceLimits.TEXT_COMPRESSION_WARNING_RATIO))
        assertFalse(ResourceLimits.triggersCompressionWarning(1_000L, 10_000L, ResourceLimits.MEDIA_COMPRESSION_WARNING_RATIO))
        assertTrue(ResourceLimits.triggersCompressionWarning(1_000L, 10_001L, ResourceLimits.MEDIA_COMPRESSION_WARNING_RATIO))

        assertFalse(ResourceLimits.exceedsAiModelSoftCap(2L * ResourceLimits.GIB, 2L * ResourceLimits.GIB))
        assertTrue(ResourceLimits.exceedsAiModelSoftCap(2L * ResourceLimits.GIB, 2L * ResourceLimits.GIB + 1L))
    }
}
