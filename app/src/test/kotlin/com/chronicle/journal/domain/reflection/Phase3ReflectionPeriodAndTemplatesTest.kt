package com.chronicle.journal.domain.reflection

import com.chronicle.journal.domain.model.ReflectionKind
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3ReflectionPeriodAndTemplatesTest {

    @Test
    fun weeklyPeriod_usesMondayToSundayAcrossYearBoundary() {
        // Sunday Dec 29, 2024 belongs to Mon Dec 23 – Sun Dec 29, 2024
        val p1 = ReflectionPeriodCalculator.periodFor(ReflectionKind.WEEKLY, LocalDate.of(2024, 12, 29))
        assertEquals(LocalDate.of(2024, 12, 23), p1.startDate)
        assertEquals(LocalDate.of(2024, 12, 29), p1.endDate)

        // Next week crosses into 2025: Mon Dec 30, 2024 – Sun Jan 5, 2025
        val next = ReflectionPeriodCalculator.shiftPeriod(p1, 1)
        assertEquals(LocalDate.of(2024, 12, 30), next.startDate)
        assertEquals(LocalDate.of(2025, 1, 5), next.endDate)
    }

    @Test
    fun monthlyPeriod_handlesLeapYearFebruaryAndMonthLengths() {
        val leapFeb = ReflectionPeriodCalculator.periodFor(ReflectionKind.MONTHLY, LocalDate.of(2024, 2, 15))
        assertEquals(LocalDate.of(2024, 2, 1), leapFeb.startDate)
        assertEquals(LocalDate.of(2024, 2, 29), leapFeb.endDate)

        val nonLeapFeb = ReflectionPeriodCalculator.periodFor(ReflectionKind.MONTHLY, LocalDate.of(2025, 2, 10))
        assertEquals(LocalDate.of(2025, 2, 1), nonLeapFeb.startDate)
        assertEquals(LocalDate.of(2025, 2, 28), nonLeapFeb.endDate)

        val janToFeb = ReflectionPeriodCalculator.shiftPeriod(
            ReflectionPeriodCalculator.periodFor(ReflectionKind.MONTHLY, LocalDate.of(2024, 1, 31)),
            1,
        )
        assertEquals(LocalDate.of(2024, 2, 29), janToFeb.endDate)
    }

    @Test
    fun annualPeriod_usesCalendarYearBoundaries() {
        val y2024 = ReflectionPeriodCalculator.periodFor(ReflectionKind.ANNUAL, LocalDate.of(2024, 7, 4))
        assertEquals(LocalDate.of(2024, 1, 1), y2024.startDate)
        assertEquals(LocalDate.of(2024, 12, 31), y2024.endDate)
    }

    @Test
    fun builtInTemplates_coverAll8ProfessionalAnd4PeriodicTemplates() {
        assertEquals(8, BuiltInReflectionTemplates.PROFESSIONAL_TEMPLATES.size)
        assertEquals(12, BuiltInReflectionTemplates.ALL.size)
        assertTrue(BuiltInReflectionTemplates.ALL.all { it.isSystemTemplate && it.prompts.isNotEmpty() })
        assertTrue(BuiltInReflectionTemplates.DAILY.toStarterMarkdown().contains("## What happened today?"))
    }
}
