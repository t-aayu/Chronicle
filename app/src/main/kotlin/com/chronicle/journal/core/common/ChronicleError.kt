package com.chronicle.journal.core.common

/**
 * Centralised error taxonomy for Chronicle.
 * Never expose raw stack traces or sensitive journal content in user-facing messages.
 */
sealed interface ChronicleError {
    val userMessage: String
    val isRetryable: Boolean

    data class ValidationFailure(
        override val userMessage: String,
    ) : ChronicleError {
        override val isRetryable: Boolean = false
    }

    data class PermissionDenial(
        val permissionName: String,
        override val userMessage: String,
    ) : ChronicleError {
        override val isRetryable: Boolean = true
    }

    data class StorageUnavailable(
        override val userMessage: String = "Selected storage location is currently unavailable.",
    ) : ChronicleError {
        override val isRetryable: Boolean = true
    }

    data class InsufficientStorage(
        val requiredBytes: Long,
        val availableBytes: Long,
        override val userMessage: String = "Not enough free storage space to complete this operation safely.",
    ) : ChronicleError {
        override val isRetryable: Boolean = false
    }

    data class UnsupportedFormat(
        override val userMessage: String = "The selected file or archive format is not supported.",
    ) : ChronicleError {
        override val isRetryable: Boolean = false
    }

    data class UnsupportedDeviceCapability(
        val capability: String,
        override val userMessage: String = "This device does not support the requested capability.",
    ) : ChronicleError {
        override val isRetryable: Boolean = false
    }

    data class CryptographicFailure(
        override val userMessage: String = "Encryption or decryption failed. Verify your password or device lock.",
    ) : ChronicleError {
        override val isRetryable: Boolean = false
    }

    data class AuthenticationFailure(
        val lockoutRemainingSeconds: Long = 0L,
        override val userMessage: String = "Authentication failed.",
    ) : ChronicleError {
        override val isRetryable: Boolean = lockoutRemainingSeconds == 0L
    }

    data class DatabaseFailure(
        override val userMessage: String = "A local database error occurred. Existing data has been preserved.",
    ) : ChronicleError {
        override val isRetryable: Boolean = true
    }

    data class AttachmentCorruption(
        val attachmentId: ChronicleId,
        override val userMessage: String = "An attachment failed integrity verification.",
    ) : ChronicleError {
        override val isRetryable: Boolean = false
    }

    data class BackupFailure(
        override val userMessage: String = "Backup could not be completed. Previous backups remain intact.",
        override val isRetryable: Boolean = true,
    ) : ChronicleError

    data class RestorationFailure(
        override val userMessage: String = "Restoration was aborted safely without altering your existing journal.",
        override val isRetryable: Boolean = false,
    ) : ChronicleError

    data class NetworkUnavailable(
        override val userMessage: String = "No network connection is available for this optional online action.",
    ) : ChronicleError {
        override val isRetryable: Boolean = true
    }

    data class AiProviderFailure(
        override val userMessage: String = "The AI provider could not complete the request.",
        override val isRetryable: Boolean = true,
    ) : ChronicleError
}
