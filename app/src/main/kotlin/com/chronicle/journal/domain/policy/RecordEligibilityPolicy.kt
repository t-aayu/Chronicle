package com.chronicle.journal.domain.policy

import com.chronicle.journal.domain.model.EntryStatus
import com.chronicle.journal.domain.model.FutureLetterStatus
import java.time.LocalDate

/**
 * Centralised privacy and visibility eligibility rules shared across
 * Timeline, Calendar, Memories, Search, and Statistics.
 */
object RecordEligibilityPolicy {

    fun isEligibleForOrdinaryTimeline(
        status: EntryStatus,
        isLocked: Boolean,
        futureLetterStatus: FutureLetterStatus?,
    ): Boolean {
        if (status != EntryStatus.PUBLISHED) return false
        if (isLocked) return false
        if (futureLetterStatus == FutureLetterStatus.SEALED) return false
        return true
    }

    fun isEligibleForSearch(
        status: EntryStatus,
        includeArchived: Boolean,
        isLocked: Boolean,
        futureLetterStatus: FutureLetterStatus?,
    ): Boolean {
        if (status == EntryStatus.TRASHED || status == EntryStatus.DRAFT) return false
        if (status == EntryStatus.ARCHIVED && !includeArchived) return false
        if (isLocked) return false
        if (futureLetterStatus == FutureLetterStatus.SEALED) return false
        return true
    }

    fun isEligibleForMemory(
        status: EntryStatus,
        excludeFromMemories: Boolean,
        isLocked: Boolean,
        futureLetterStatus: FutureLetterStatus?,
        occurredDate: LocalDate,
        today: LocalDate,
        requirePriorYear: Boolean,
    ): Boolean {
        if (status != EntryStatus.PUBLISHED) return false
        if (excludeFromMemories || isLocked) return false
        if (futureLetterStatus == FutureLetterStatus.SEALED) return false
        return if (requirePriorYear) {
            occurredDate.year < today.year &&
                occurredDate.month == today.month &&
                occurredDate.dayOfMonth == today.dayOfMonth
        } else {
            occurredDate.isBefore(today)
        }
    }

    fun isEligibleForStatistics(
        status: EntryStatus,
        isLocked: Boolean,
        futureLetterStatus: FutureLetterStatus?,
    ): Boolean {
        if (status != EntryStatus.PUBLISHED && status != EntryStatus.ARCHIVED) return false
        if (isLocked) return false
        if (futureLetterStatus == FutureLetterStatus.SEALED) return false
        return true
    }
}
