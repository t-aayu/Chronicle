package com.chronicle.journal.domain.model

import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.TrashRetentionPolicy
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

enum class EntryType(
    val stableId: String,
    val displayName: String,
    val phase1ANote: String? = null,
) {
    DAILY_JOURNAL("daily_journal", "Daily Journal"),
    PROFESSIONAL_REFLECTION("professional_reflection", "Professional Reflection"),
    LESSON_LEARNED("lesson_learned", "Lesson Learned", "Lessons Library extraction arrives in Phase 3."),
    MILESTONE("milestone", "Milestone"),
    MEMORABLE_CONVERSATION("memorable_conversation", "Memorable Conversation"),
    TRAVEL_EXPERIENCE("travel_experience", "Travel & Experience"),
    DECISION_REFLECTION("decision_reflection", "Decision Reflection", "Structured review scheduling arrives in Phase 3."),
    THOUGHTS_QUOTATIONS("thoughts_quotations", "Thoughts & Quotations"),
    GRATITUDE("gratitude", "Gratitude"),
    LETTER_TO_FUTURE_SELF("letter_to_future_self", "Letter to Future Self", "Reveal-date reminders arrive in Phase 3."),
    PHOTO_JOURNAL("photo_journal", "Photo Journal", "Photo attachments arrive in Phase 2."),
    VOICE_JOURNAL("voice_journal", "Voice Journal", "Voice recording arrives in Phase 2.");

    companion object {
        fun fromStableId(id: String?): EntryType =
            entries.firstOrNull { it.stableId == id } ?: DAILY_JOURNAL
    }
}

enum class EntryStatus {
    DRAFT,
    PUBLISHED,
    ARCHIVED,
    TRASHED,
}

enum class SpaceKind {
    PERSONAL,
    PROFESSIONAL,
}

enum class SpaceFilter(val spaceId: String?, val label: String) {
    ALL(null, "All Spaces"),
    PERSONAL("personal", "Personal"),
    PROFESSIONAL("professional", "Professional"),
}

data class JournalSpace(
    val id: String,
    val kind: SpaceKind,
    val name: String,
    val description: String,
)

data class ManagedAttachment(
    val id: ChronicleId,
    val mediaType: String,
    val sha256Hex: String,
    val mimeType: String,
    val byteSize: Long,
    val encryptedFileName: String,
    val thumbnailFileName: String?,
    val width: Int?,
    val height: Int?,
    val createdAtUtc: Instant,
)

data class Chapter(
    val id: ChronicleId,
    val parentChapterId: ChronicleId?,
    val title: String,
    val description: String,
    val coverAttachmentId: ChronicleId?,
    val startDate: LocalDate,
    val endDate: LocalDate?,
    val createdAtUtc: Instant,
    val updatedAtUtc: Instant,
)

data class ChapterWithCount(
    val chapter: Chapter,
    val entryCount: Int,
)

data class JournalCollection(
    val id: ChronicleId,
    val title: String,
    val description: String,
    val createdAtUtc: Instant,
    val updatedAtUtc: Instant,
)

data class CollectionWithCount(
    val collection: JournalCollection,
    val entryCount: Int,
)

data class JournalEntry(
    val id: ChronicleId,
    val title: String?,
    val markdownBody: String,
    val entryType: EntryType,
    val spaceId: String = "personal",
    val occurredDate: LocalDate,
    val occurredTime: LocalTime?,
    val occurredZoneId: ZoneId,
    val createdAtUtc: Instant,
    val updatedAtUtc: Instant,
    val publishedAtUtc: Instant?,
    val status: EntryStatus,
    val templateId: ChronicleId?,
    val templateVersion: Int?,
    val version: Long,
    val currentRevisionId: ChronicleId? = null,
    val isFavorite: Boolean = false,
    val isBookmarked: Boolean = false,
    val categoryId: ChronicleId? = null,
    val archivedAtUtc: Instant? = null,
    val deletedAtUtc: Instant? = null,
    val preTrashStatus: EntryStatus? = null,
    val excludeFromMemories: Boolean = false,
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: UNTITLED_FALLBACK

    companion object {
        const val UNTITLED_FALLBACK = "Untitled entry"
    }
}

data class EntryRevision(
    val id: ChronicleId,
    val entryId: ChronicleId,
    val parentRevisionId: ChronicleId?,
    val revisionNumber: Int,
    val titleSnapshot: String?,
    val markdownSnapshot: String,
    val entryTypeSnapshot: EntryType,
    val occurredDateSnapshot: LocalDate,
    val occurredTimeSnapshot: LocalTime?,
    val occurredZoneIdSnapshot: ZoneId,
    val isOriginalPublished: Boolean,
    val isMigratedBaseline: Boolean,
    val isPinned: Boolean,
    val hasExternalReference: Boolean,
    val createdAtUtc: Instant,
) {
    val displayTitle: String
        get() = titleSnapshot?.takeIf { it.isNotBlank() } ?: JournalEntry.UNTITLED_FALLBACK
}

data class Tag(
    val id: ChronicleId,
    val name: String,
    val createdAtUtc: Instant,
)

data class TagWithCount(
    val tag: Tag,
    val entryCount: Int,
)

data class Category(
    val id: ChronicleId,
    val name: String,
    val createdAtUtc: Instant,
)

data class CategoryWithCount(
    val category: Category,
    val entryCount: Int,
)

enum class TrashRetentionOption(
    val days: Int?,
    val label: String,
) {
    SEVEN_DAYS(7, "7 days"),
    THIRTY_DAYS(TrashRetentionPolicy.DEFAULT_TRASH_RETENTION_DAYS, "30 days (default)"),
    NINETY_DAYS(90, "90 days"),
    MANUAL_ONLY(null, "Until manually emptied");

    companion object {
        fun fromDays(days: Int?): TrashRetentionOption =
            entries.firstOrNull { it.days == days } ?: THIRTY_DAYS
    }
}

data class JournalDraft(
    val id: ChronicleId,
    val entryId: ChronicleId?,
    val title: String?,
    val markdownBody: String,
    val entryType: EntryType,
    val spaceId: String = "personal",
    val occurredDate: LocalDate,
    val occurredTime: LocalTime?,
    val occurredZoneId: ZoneId,
    val templateId: ChronicleId?,
    val templateVersion: Int?,
    val updatedAtUtc: Instant,
) {
    val displayTitle: String
        get() = title?.takeIf { it.isNotBlank() } ?: JournalEntry.UNTITLED_FALLBACK
}

data class JournalTemplate(
    val id: ChronicleId,
    val name: String,
    val defaultEntryType: EntryType,
    val latestVersion: Int,
    val markdownContent: String,
    val prompts: List<String>,
    val createdAtUtc: Instant,
    val updatedAtUtc: Instant,
)

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class EditorMode {
    RICH_TEXT,
    MARKDOWN,
}

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColorEnabled: Boolean = false,
    val defaultEditorMode: EditorMode = EditorMode.RICH_TEXT,
    val trashRetentionDays: Int? = TrashRetentionPolicy.DEFAULT_TRASH_RETENTION_DAYS,
    val selectedSpaceFilter: SpaceFilter = SpaceFilter.ALL,
    val locationTaggingEnabled: Boolean = false,
    val preferPreciseLocation: Boolean = false,
    val defaultPlaybackSpeed: Float = 1.0f,
    val preferredTranscriptionLanguage: String = "auto",
    val memoriesEnabled: Boolean = true,
)

enum class AttachmentKind(val storageType: String, val displayName: String) {
    PHOTOGRAPH("PHOTOGRAPH", "Photograph"),
    DOCUMENT("DOCUMENT", "Document"),
    AUDIO("AUDIO", "Voice Recording"),
    CHAPTER_COVER("CHAPTER_COVER", "Chapter Cover");

    companion object {
        fun fromStorageType(raw: String): AttachmentKind =
            entries.firstOrNull { it.storageType == raw } ?: DOCUMENT
    }
}

enum class TranscriptStatus {
    NONE,
    COMPLETED,
    FAILED,
    CANCELLED;

    companion object {
        fun fromRaw(raw: String?): TranscriptStatus =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

data class EntryAttachment(
    val id: ChronicleId,
    val kind: AttachmentKind,
    val sha256Hex: String,
    val mimeType: String,
    val byteSize: Long,
    val encryptedFileName: String,
    val thumbnailFileName: String?,
    val width: Int?,
    val height: Int?,
    val originalFileName: String?,
    val displayLabel: String?,
    val caption: String?,
    val sortOrder: Int,
    val durationMs: Long?,
    val sampleRateHz: Int?,
    val codec: String?,
    val transcriptText: String?,
    val transcriptLanguage: String?,
    val transcriptStatus: TranscriptStatus,
    val transcriptUpdatedAtUtc: Instant?,
    val createdAtUtc: Instant,
) {
    val effectiveTitle: String
        get() = displayLabel?.takeIf { it.isNotBlank() }
            ?: originalFileName?.takeIf { it.isNotBlank() }
            ?: "${kind.displayName} (${id.value.take(6)})"
}

data class AudioBookmark(
    val id: ChronicleId,
    val attachmentId: ChronicleId,
    val positionMs: Long,
    val label: String?,
    val createdAtUtc: Instant,
)

enum class LocationSource(val label: String) {
    FOREGROUND_APPROXIMATE("Approximate device location"),
    FOREGROUND_PRECISE("Precise device location"),
    MANUAL("Manually entered");

    companion object {
        fun fromRaw(raw: String): LocationSource =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

data class EntryLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val placeName: String?,
    val source: LocationSource,
    val capturedAtUtc: Instant,
)

enum class ReflectionKind(val displayName: String) {
    DAILY("Daily Reflection"),
    WEEKLY("Weekly Reflection"),
    MONTHLY("Monthly Reflection"),
    ANNUAL("Annual Reflection"),
    PROFESSIONAL("Professional Reflection");

    companion object {
        fun fromRaw(raw: String): ReflectionKind =
            entries.firstOrNull { it.name == raw } ?: DAILY
    }
}

data class ReflectionSummary(
    val entryId: ChronicleId,
    val title: String?,
    val entryType: EntryType,
    val spaceId: String,
    val occurredDate: LocalDate,
    val status: EntryStatus,
    val kind: ReflectionKind,
    val periodStartDate: LocalDate,
    val periodEndDate: LocalDate,
    val systemTemplateId: String?,
    val templateTitleSnapshot: String?,
    val referencedEntryIds: List<ChronicleId>,
    val isCompleted: Boolean,
    val createdAtUtc: Instant,
    val updatedAtUtc: Instant,
)

data class Lesson(
    val id: ChronicleId,
    val title: String,
    val description: String,
    val contextText: String?,
    val practicalTakeaway: String?,
    val sourceEntryId: ChronicleId?,
    val sourceRevisionId: ChronicleId?,
    val sourceExcerpt: String?,
    val categoryId: ChronicleId?,
    val spaceId: String,
    val isFavorite: Boolean,
    val createdAtUtc: Instant,
    val updatedAtUtc: Instant,
)

enum class DecisionStatus(val displayName: String) {
    DRAFT("Draft"),
    DECIDED("Decided"),
    UNDER_REVIEW("Under Review"),
    CLOSED("Closed");

    companion object {
        fun fromRaw(raw: String): DecisionStatus =
            entries.firstOrNull { it.name == raw } ?: DECIDED
    }
}

data class DecisionRecord(
    val id: ChronicleId,
    val entryId: ChronicleId?,
    val title: String,
    val decisionDate: LocalDate,
    val contextStatement: String,
    val alternatives: List<String>,
    val chosenOption: String,
    val rationale: String,
    val assumptions: String?,
    val expectedOutcome: String?,
    val risks: String?,
    val confidenceLevel: Int?,
    val status: DecisionStatus,
    val categoryId: ChronicleId?,
    val spaceId: String,
    val createdAtUtc: Instant,
    val updatedAtUtc: Instant,
)

enum class DecisionReviewStatus(val displayName: String) {
    SCHEDULED("Scheduled"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled");

    companion object {
        fun fromRaw(raw: String): DecisionReviewStatus =
            entries.firstOrNull { it.name == raw } ?: SCHEDULED
    }
}

data class DecisionReview(
    val id: ChronicleId,
    val decisionId: ChronicleId,
    val scheduledDate: LocalDate,
    val completedDate: LocalDate?,
    val status: DecisionReviewStatus,
    val observedOutcome: String?,
    val outcomeComparison: String?,
    val assumptionsOutcome: String?,
    val lessonsLearned: String?,
    val decisionRemainsAppropriate: Boolean?,
    val followUpAction: String?,
    val sourceEntryIds: List<ChronicleId>,
    val createdAtUtc: Instant,
    val updatedAtUtc: Instant,
)

enum class FutureLetterStatus(val displayName: String) {
    DRAFT("Draft"),
    SEALED("Sealed"),
    AVAILABLE("Available to Open"),
    OPENED("Opened");

    companion object {
        fun fromRaw(raw: String): FutureLetterStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

data class FutureLetter(
    val id: ChronicleId,
    val entryId: ChronicleId,
    val titleSnapshot: String?,
    val writtenDate: LocalDate,
    val revealDate: LocalDate,
    val spaceId: String,
    val status: FutureLetterStatus,
    val openedAtUtc: Instant?,
    val openedEarly: Boolean,
    val followUpNote: String?,
    val createdAtUtc: Instant,
    val updatedAtUtc: Instant,
)

enum class ReminderKind {
    DECISION_REVIEW,
    FUTURE_LETTER;

    companion object {
        fun fromRaw(raw: String): ReminderKind =
            entries.firstOrNull { it.name == raw } ?: DECISION_REVIEW
    }
}

enum class TimelineSortOrder {
    NEWEST_FIRST,
    OLDEST_FIRST,
}

enum class SearchResultKind(val label: String) {
    JOURNAL_ENTRY("Journal Entry"),
    LESSON("Lesson"),
    DECISION("Decision"),
}

data class SearchFilterState(
    val entryTypes: Set<EntryType> = emptySet(),
    val spaceFilter: SpaceFilter = SpaceFilter.ALL,
    val chapterId: ChronicleId? = null,
    val includeSubchapters: Boolean = false,
    val collectionId: ChronicleId? = null,
    val categoryId: ChronicleId? = null,
    val tagIds: Set<ChronicleId> = emptySet(),
    val matchAllTags: Boolean = false,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val favoritesOnly: Boolean = false,
    val bookmarkedOnly: Boolean = false,
    val hasPhotosOnly: Boolean = false,
    val hasAudioOnly: Boolean = false,
    val hasDocumentsOnly: Boolean = false,
    val includeArchived: Boolean = false,
) {
    val isEmpty: Boolean
        get() = entryTypes.isEmpty() &&
            spaceFilter == SpaceFilter.ALL &&
            chapterId == null &&
            collectionId == null &&
            categoryId == null &&
            tagIds.isEmpty() &&
            startDate == null &&
            endDate == null &&
            !favoritesOnly &&
            !bookmarkedOnly &&
            !hasPhotosOnly &&
            !hasAudioOnly &&
            !hasDocumentsOnly &&
            !includeArchived
}

data class SearchResultItem(
    val id: ChronicleId,
    val kind: SearchResultKind,
    val title: String,
    val snippet: String,
    val occurredDate: LocalDate,
    val spaceId: String,
    val entryType: EntryType? = null,
)

data class CalendarDayCount(
    val date: LocalDate,
    val count: Int,
)

data class OnThisDayMemory(
    val entry: JournalEntry,
    val yearsAgo: Int,
)

data class WritingActivityDay(
    val date: LocalDate,
    val count: Int,
)

data class JournalStatistics(
    val totalPublishedEntries: Int,
    val totalArchivedEntries: Int,
    val entriesThisMonth: Int,
    val entriesThisYear: Int,
    val totalWords: Long,
    val averageWordsPerEntry: Int,
    val activeWritingDays: Int,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val activeDaysThisMonth: Int,
    val activeDaysThisYear: Int,
    val personalEntries: Int,
    val professionalEntries: Int,
    val photoCount: Int,
    val audioCount: Int,
    val documentCount: Int,
    val totalAttachmentBytes: Long,
    val reflectionCount: Int,
    val lessonCount: Int,
    val decisionCount: Int,
    val completedReviewCount: Int,
    val entryTypeCounts: Map<EntryType, Int>,
)

data class ChapterStatistics(
    val chapterId: ChronicleId,
    val directEntryCount: Int,
    val totalWithDescendantsCount: Int,
    val earliestEntryDate: LocalDate?,
    val latestEntryDate: LocalDate?,
    val totalWords: Long,
    val photoCount: Int,
    val audioCount: Int,
    val documentCount: Int,
    val associatedLessonCount: Int,
    val entryTypeCounts: Map<EntryType, Int>,
)

data class TagAnalyticsItem(
    val tag: Tag,
    val count: Int,
)

data class CategoryAnalyticsItem(
    val category: Category,
    val count: Int,
)
