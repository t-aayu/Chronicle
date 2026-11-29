package com.chronicle.journal.data.repository

import com.chronicle.journal.core.database.ChapterParentLink
import com.chronicle.journal.domain.model.SpaceFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterCycleAndDateTest {

    @Test
    fun wouldCreateCycle_rejectsSelfParenting() {
        val links = listOf(ChapterParentLink(id = "ch-a", parentChapterId = null))
        assertTrue(RoomChapterRepository.wouldCreateCycle("ch-a", "ch-a", links))
    }

    @Test
    fun wouldCreateCycle_rejectsDirectAndTransitiveCycles() {
        // Hierarchy: ch-a -> ch-b -> ch-c
        val links = listOf(
            ChapterParentLink(id = "ch-a", parentChapterId = null),
            ChapterParentLink(id = "ch-b", parentChapterId = "ch-a"),
            ChapterParentLink(id = "ch-c", parentChapterId = "ch-b"),
            ChapterParentLink(id = "ch-d", parentChapterId = null),
        )

        // Making ch-a a child of ch-b or ch-c would create a cycle
        assertTrue(RoomChapterRepository.wouldCreateCycle("ch-a", "ch-b", links))
        assertTrue(RoomChapterRepository.wouldCreateCycle("ch-a", "ch-c", links))
        // Making ch-b a child of ch-c would create a cycle
        assertTrue(RoomChapterRepository.wouldCreateCycle("ch-b", "ch-c", links))
    }

    @Test
    fun wouldCreateCycle_allowsValidParentAssignment() {
        val links = listOf(
            ChapterParentLink(id = "ch-a", parentChapterId = null),
            ChapterParentLink(id = "ch-b", parentChapterId = "ch-a"),
            ChapterParentLink(id = "ch-c", parentChapterId = "ch-b"),
            ChapterParentLink(id = "ch-d", parentChapterId = null),
        )

        // Reparenting ch-a under independent root ch-d is valid
        assertFalse(RoomChapterRepository.wouldCreateCycle("ch-a", "ch-d", links))
        // Reparenting ch-c directly under ch-a is valid
        assertFalse(RoomChapterRepository.wouldCreateCycle("ch-c", "ch-a", links))
    }

    @Test
    fun spaceFilter_mapsToExpectedSpaceIds() {
        assertNull(SpaceFilter.ALL.spaceId)
        assertEquals("personal", SpaceFilter.PERSONAL.spaceId)
        assertEquals("professional", SpaceFilter.PROFESSIONAL.spaceId)
    }
}
