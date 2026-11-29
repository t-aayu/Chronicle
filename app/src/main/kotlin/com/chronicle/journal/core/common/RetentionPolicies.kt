package com.chronicle.journal.core.common

/**
 * Pure, independently testable policy contracts for OD-003 (Backup Retention),
 * OD-004 (Trash Retention), and OD-005 (Revision Retention).
 */
enum class BackupKind {
    SCHEDULED,
    MANUAL,
    PRE_RESTORE_SAFETY,
}

data class BackupRetentionPolicy(
    val dailyCount: Int = DEFAULT_DAILY_COUNT,
    val weeklyCount: Int = DEFAULT_WEEKLY_COUNT,
    val monthlyCount: Int = DEFAULT_MONTHLY_COUNT,
) {
    init {
        require(dailyCount >= 0) { "Daily retention count must be non-negative" }
        require(weeklyCount >= 0) { "Weekly retention count must be non-negative" }
        require(monthlyCount >= 0) { "Monthly retention count must be non-negative" }
        require(dailyCount + weeklyCount + monthlyCount >= 1) {
            "At least one scheduled retention slot must be enabled to preserve a recovery point"
        }
    }

    /**
     * Maximum distinct archives retained when no single archive satisfies multiple categories.
     * Actual retained count may be lower when categories overlap.
     */
    val maxDistinctScheduledArchives: Int
        get() = dailyCount + weeklyCount + monthlyCount

    fun isEligibleForScheduledPruning(kind: BackupKind): Boolean = kind == BackupKind.SCHEDULED

    companion object {
        const val DEFAULT_DAILY_COUNT = 3
        const val DEFAULT_WEEKLY_COUNT = 2
        const val DEFAULT_MONTHLY_COUNT = 1
    }
}

data class TrashRetentionPolicy(
    val retentionDays: Int? = DEFAULT_TRASH_RETENTION_DAYS,
) {
    init {
        if (retentionDays != null) {
            require(retentionDays > 0) { "Trash retention days must be positive or null for manual-only" }
        }
    }

    companion object {
        const val DEFAULT_TRASH_RETENTION_DAYS = 30
    }
}

data class RevisionRetentionCandidate(
    val revisionId: ChronicleId,
    val revisionNumber: Int,
    val isOriginalPublished: Boolean,
    val isPinned: Boolean,
    val hasExternalReference: Boolean,
)

data class RevisionRetentionPolicy(
    val maxRevisionsPerEntry: Int = DEFAULT_MAX_REVISIONS,
    val protectedRecentCount: Int = DEFAULT_PROTECTED_RECENT,
) {
    init {
        require(maxRevisionsPerEntry >= 1) { "Max revisions per entry must be at least 1" }
        require(protectedRecentCount >= 1) { "Protected recent count must be at least 1" }
    }

    /**
     * Returns IDs of revisions eligible for pruning, ordered oldest-first.
     * Always protects: original published revision, latest [protectedRecentCount] revisions,
     * all pinned revisions, and all revisions referenced by lessons/decisions/attachments.
     * If protected revisions alone exceed [maxRevisionsPerEntry], none are deleted.
     */
    fun selectPrunableRevisionIds(revisions: List<RevisionRetentionCandidate>): List<ChronicleId> {
        if (revisions.size <= maxRevisionsPerEntry) return emptyList()

        val sortedNewestFirst = revisions.sortedByDescending { it.revisionNumber }
        val recentIds = sortedNewestFirst.take(protectedRecentCount).mapTo(hashSetOf()) { it.revisionId }

        val protectedIds = revisions
            .filter {
                it.isOriginalPublished ||
                    it.isPinned ||
                    it.hasExternalReference ||
                    it.revisionId in recentIds
            }
            .mapTo(hashSetOf()) { it.revisionId }

        val excessCount = revisions.size - maxRevisionsPerEntry
        return revisions
            .sortedBy { it.revisionNumber }
            .filter { it.revisionId !in protectedIds }
            .take(excessCount)
            .map { it.revisionId }
    }

    companion object {
        const val DEFAULT_MAX_REVISIONS = 100
        const val DEFAULT_PROTECTED_RECENT = 20
    }
}
