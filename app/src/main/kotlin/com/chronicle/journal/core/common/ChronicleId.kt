package com.chronicle.journal.core.common

import java.util.UUID

/**
 * Stable UUID-based identity for all portable Chronicle records.
 * Never rely solely on local integer primary keys for records that must survive
 * backup, restoration, device migration, or conflict resolution.
 */
@JvmInline
value class ChronicleId(val value: String) {
    init {
        require(isValidUuid(value)) { "Invalid Chronicle UUID: $value" }
    }

    companion object {
        fun random(): ChronicleId = ChronicleId(UUID.randomUUID().toString())

        fun parseOrNull(raw: String?): ChronicleId? {
            if (raw.isNullOrBlank()) return null
            return if (isValidUuid(raw)) ChronicleId(raw) else null
        }

        fun isValidUuid(raw: String): Boolean =
            runCatching { UUID.fromString(raw).toString().equals(raw, ignoreCase = true) }
                .getOrDefault(false)
    }
}
