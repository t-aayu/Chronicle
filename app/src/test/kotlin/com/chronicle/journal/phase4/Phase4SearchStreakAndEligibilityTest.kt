package com.chronicle.journal.phase4

import com.chronicle.journal.data.repository.FtsQuerySanitizer
import com.chronicle.journal.data.repository.MarkdownWordCounter
import com.chronicle.journal.data.repository.OnThisDayPolicy
import com.chronicle.journal.data.repository.StreakCalculator
import com.chronicle.journal.domain.model.EntryStatus
import com.chronicle.journal.domain.model.FutureLetterStatus
import com.chronicle.journal.domain.policy.RecordEligibilityPolicy
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase4SearchStreakAndEligibilityTest {

    @Test
    fun `RecordEligibilityPolicy enforces sealed letter, trash, archive, and memory rules`() {
        val today = LocalDate.of(2026, 5, 10)
        val pastYearSameDay = LocalDate.of(2024, 5, 10)

        assertTrue(RecordEligibilityPolicy.isEligibleForOrdinaryTimeline(EntryStatus.PUBLISHED, false, null))
        assertFalse(RecordEligibilityPolicy.isEligibleForOrdinaryTimeline(EntryStatus.PUBLISHED, false, FutureLetterStatus.SEALED))
        assertFalse(RecordEligibilityPolicy.isEligibleForOrdinaryTimeline(EntryStatus.ARCHIVED, false, null))
        assertFalse(RecordEligibilityPolicy.isEligibleForOrdinaryTimeline(EntryStatus.TRASHED, false, null))

        assertTrue(RecordEligibilityPolicy.isEligibleForSearch(EntryStatus.PUBLISHED, false, false, null))
        assertFalse(RecordEligibilityPolicy.isEligibleForSearch(EntryStatus.ARCHIVED, false, false, null))
        assertTrue(RecordEligibilityPolicy.isEligibleForSearch(EntryStatus.ARCHIVED, true, false, null))
        assertFalse(RecordEligibilityPolicy.isEligibleForSearch(EntryStatus.PUBLISHED, true, false, FutureLetterStatus.SEALED))

        assertTrue(
            RecordEligibilityPolicy.isEligibleForMemory(
                status = EntryStatus.PUBLISHED,
                excludeFromMemories = false,
                isLocked = false,
                futureLetterStatus = null,
                occurredDate = pastYearSameDay,
                today = today,
                requirePriorYear = true,
            ),
        )
        assertFalse(
            RecordEligibilityPolicy.isEligibleForMemory(
                status = EntryStatus.PUBLISHED,
                excludeFromMemories = true,
                isLocked = false,
                futureLetterStatus = null,
                occurredDate = pastYearSameDay,
                today = today,
                requirePriorYear = true,
            ),
        )
    }

    @Test
    fun `FtsQuerySanitizer handles English, Hindi, quotes, operators, and malformed input`() {
        assertNull(FtsQuerySanitizer.sanitize("   "))
        assertNull(FtsQuerySanitizer.sanitize("\"\"***---()"))
        assertEquals("\"field\"* \"leadership\"*", FtsQuerySanitizer.sanitize("field leadership"))
        assertEquals("\"अधिकारी\"* \"डायरी\"*", FtsQuerySanitizer.sanitize("अधिकारी डायरी"))
        assertEquals("\"AND\"* \"OR\"* \"NOT\"*", FtsQuerySanitizer.sanitize("AND OR NOT"))
        assertEquals("\"alpha\"* \"beta\"*", FtsQuerySanitizer.sanitize("\"alpha\" (beta)* -^:"))
    }

    @Test
    fun `MarkdownWordCounter strips Markdown syntax and counts English and Hindi words accurately`() {
        val md = """
            # Heading Title
            
            **Bold** and *italic* [link text](https://example.com) ![img](a.png)
            - Bullet one
            अधिकारी डायरी प्रविष्टि
        """.trimIndent()
        // Heading(1) Title(2) Bold(3) and(4) italic(5) link(6) text(7) img(8) Bullet(9) one(10) अधिकारी(11) डायरी(12) प्रविष्टि(13)
        assertEquals(13, MarkdownWordCounter.countWords(md))
        assertEquals(0, MarkdownWordCounter.countWords("   \n\t  "))
    }

    @Test
    fun `StreakCalculator preserves streak through yesterday until today ends and handles leap years`() {
        val today = LocalDate.of(2024, 3, 2)
        val dates = setOf(
            LocalDate.of(2024, 2, 28),
            LocalDate.of(2024, 2, 29),
            LocalDate.of(2024, 3, 1), // yesterday
        )
        val result = StreakCalculator.calculate(dates, today)
        assertEquals(3, result.currentStreakDays)
        assertEquals(3, result.longestStreakDays)

        // Gap of 2 days breaks current streak
        val brokenToday = LocalDate.of(2024, 3, 3)
        val broken = StreakCalculator.calculate(dates, brokenToday)
        assertEquals(0, broken.currentStreakDays)
        assertEquals(3, broken.longestStreakDays)
    }

    @Test
    fun `OnThisDayPolicy enforces exact Feb 29 leap-day policy`() {
        val feb29Entry = LocalDate.of(2020, 2, 29)
        assertFalse(OnThisDayPolicy.matches(feb29Entry, LocalDate.of(2025, 2, 28)))
        assertTrue(OnThisDayPolicy.matches(feb29Entry, LocalDate.of(2024, 2, 29)))
        assertFalse(OnThisDayPolicy.matches(LocalDate.of(2024, 2, 29), LocalDate.of(2024, 2, 29)))
    }
}
