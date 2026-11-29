package com.chronicle.journal.domain.model

import com.chronicle.journal.core.common.ChronicleId
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class JournalModelsTest {
    @Test
    fun entryDisplayTitle_fallsBackToPrivacySafeUntitled() {
        val entry = JournalEntry(
            id = ChronicleId.random(),
            title = "   ",
            markdownBody = "Body",
            entryType = EntryType.DAILY_JOURNAL,
            occurredDate = LocalDate.of(2026, 11, 27),
            occurredTime = null,
            occurredZoneId = ZoneId.of("Asia/Kolkata"),
            createdAtUtc = Instant.EPOCH,
            updatedAtUtc = Instant.EPOCH,
            publishedAtUtc = Instant.EPOCH,
            status = EntryStatus.PUBLISHED,
            templateId = null,
            templateVersion = null,
            version = 1L,
        )
        assertEquals("Untitled entry", entry.displayTitle)
    }

    @Test
    fun entryTypes_roundTripByStableId() {
        for (type in EntryType.entries) {
            assertEquals(type, EntryType.fromStableId(type.stableId))
        }
        assertEquals(EntryType.DAILY_JOURNAL, EntryType.fromStableId("unknown_future_type"))
    }
}
