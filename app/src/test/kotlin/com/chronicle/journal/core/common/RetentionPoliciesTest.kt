package com.chronicle.journal.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RetentionPoliciesTest {
    @Test
    fun backupRetention_defaultsTo321AndProtectsManualAndSafetyBackups() {
        val policy = BackupRetentionPolicy()
        assertEquals(3, policy.dailyCount)
        assertEquals(2, policy.weeklyCount)
        assertEquals(1, policy.monthlyCount)
        assertEquals(6, policy.maxDistinctScheduledArchives)

        assertTrue(policy.isEligibleForScheduledPruning(BackupKind.SCHEDULED))
        assertFalse(policy.isEligibleForScheduledPruning(BackupKind.MANUAL))
        assertFalse(policy.isEligibleForScheduledPruning(BackupKind.PRE_RESTORE_SAFETY))
    }

    @Test(expected = IllegalArgumentException::class)
    fun backupRetention_rejectsNegativeCounts() {
        BackupRetentionPolicy(dailyCount = -1, weeklyCount = 2, monthlyCount = 1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun backupRetention_rejectsAllZeroSlots() {
        BackupRetentionPolicy(dailyCount = 0, weeklyCount = 0, monthlyCount = 0)
    }

    @Test
    fun trashRetention_defaultsTo30DaysAndAllowsManualOnly() {
        assertEquals(30, TrashRetentionPolicy().retentionDays)
        assertEquals(null, TrashRetentionPolicy(retentionDays = null).retentionDays)
    }

    @Test(expected = IllegalArgumentException::class)
    fun trashRetention_rejectsNonPositiveDays() {
        TrashRetentionPolicy(retentionDays = 0)
    }

    @Test
    fun revisionRetention_preservesOriginalRecentPinnedAndReferencedRevisions() {
        val policy = RevisionRetentionPolicy()
        assertEquals(100, policy.maxRevisionsPerEntry)
        assertEquals(20, policy.protectedRecentCount)

        val revisions = (1..105).map { num ->
            RevisionRetentionCandidate(
                revisionId = ChronicleId.random(),
                revisionNumber = num,
                isOriginalPublished = num == 1,
                isPinned = num == 2,
                hasExternalReference = num == 3,
            )
        }

        val toPrune = policy.selectPrunableRevisionIds(revisions)
        assertEquals(5, toPrune.size)
        // Revisions 1 (original), 2 (pinned), 3 (referenced) must be skipped -> prunes 4, 5, 6, 7, 8
        val prunedNumbers = toPrune.map { id -> revisions.first { it.revisionId == id }.revisionNumber }
        assertEquals(listOf(4, 5, 6, 7, 8), prunedNumbers)
    }

    @Test
    fun revisionRetention_neverDeletesProtectedRevisionsEvenAboveLimit() {
        val policy = RevisionRetentionPolicy(maxRevisionsPerEntry = 5, protectedRecentCount = 2)
        val revisions = (1..8).map { num ->
            RevisionRetentionCandidate(
                revisionId = ChronicleId.random(),
                revisionNumber = num,
                isOriginalPublished = num == 1,
                isPinned = true,
                hasExternalReference = false,
            )
        }

        val toPrune = policy.selectPrunableRevisionIds(revisions)
        assertTrue(toPrune.isEmpty())
    }
}
