package com.chronicle.journal.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LabelNormalizationTest {
    @Test
    fun cleanDisplayLabel_rejectsBlankAndCollapsesSpaces() {
        assertNull(RoomOrganizationRepository.cleanDisplayLabel("   \t\n "))
        assertEquals("Field Notes", RoomOrganizationRepository.cleanDisplayLabel("  Field   Notes  "))
        assertEquals("हिन्दी   लेख".replace(Regex("\\s+"), " "), RoomOrganizationRepository.cleanDisplayLabel("  हिन्दी   लेख "))
    }

    @Test
    fun normalizeLabel_matchesCaseAndWhitespaceEquivalents() {
        val a = RoomOrganizationRepository.normalizeLabel("  Morning   Run ")
        val b = RoomOrganizationRepository.normalizeLabel("morning run")
        assertEquals(a, b)
    }
}
