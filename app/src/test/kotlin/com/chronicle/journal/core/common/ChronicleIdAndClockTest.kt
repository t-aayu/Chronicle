package com.chronicle.journal.core.common

import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChronicleIdAndClockTest {
    @Test
    fun chronicleId_generatesAndValidatesUuid() {
        val id = ChronicleId.random()
        assertTrue(ChronicleId.isValidUuid(id.value))
        assertNotNull(ChronicleId.parseOrNull(id.value))
        assertNull(ChronicleId.parseOrNull("not-a-uuid"))
        assertFalse(ChronicleId.isValidUuid("../evil"))
    }

    @Test
    fun clockProvider_respectsInjectedClockAndZone() {
        val fixedInstant = Instant.parse("2024-02-29T18:30:00Z")
        val istZone = ZoneId.of("Asia/Kolkata") // UTC+5:30 -> 2024-03-01 00:00 in IST
        val provider = SystemClockProvider(
            clock = Clock.fixed(fixedInstant, ZoneId.of("UTC")),
            zoneProvider = { istZone },
        )

        assertEquals(fixedInstant, provider.nowInstant())
        assertEquals(LocalDate.of(2024, 3, 1), provider.todayLocalDate())
    }
}
