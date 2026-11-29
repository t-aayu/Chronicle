package com.chronicle.journal.domain.repository

import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.AudioBookmark
import com.chronicle.journal.domain.model.CalendarDayCount
import com.chronicle.journal.domain.model.Category
import com.chronicle.journal.domain.model.CategoryAnalyticsItem
import com.chronicle.journal.domain.model.CategoryWithCount
import com.chronicle.journal.domain.model.Chapter
import com.chronicle.journal.domain.model.ChapterStatistics
import com.chronicle.journal.domain.model.ChapterWithCount
import com.chronicle.journal.domain.model.CollectionWithCount
import com.chronicle.journal.domain.model.DecisionRecord
import com.chronicle.journal.domain.model.DecisionReview
import com.chronicle.journal.domain.model.DecisionStatus
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.EntryAttachment
import com.chronicle.journal.domain.model.EntryLocation
import com.chronicle.journal.domain.model.FutureLetter
import com.chronicle.journal.domain.model.JournalStatistics
import com.chronicle.journal.domain.model.Lesson
import com.chronicle.journal.domain.model.OnThisDayMemory
import com.chronicle.journal.domain.model.ReflectionKind
import com.chronicle.journal.domain.model.ReflectionSummary
import com.chronicle.journal.domain.model.SearchFilterState
import com.chronicle.journal.domain.model.SearchResultItem
import com.chronicle.journal.domain.model.TagAnalyticsItem
import com.chronicle.journal.domain.model.TimelineSortOrder
import com.chronicle.journal.domain.model.WritingActivityDay
import com.chronicle.journal.domain.model.EntryRevision
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.JournalCollection
import com.chronicle.journal.domain.model.JournalDraft
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.model.JournalSpace
import com.chronicle.journal.domain.model.JournalTemplate
import com.chronicle.journal.domain.model.ManagedAttachment
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.Tag
import com.chronicle.journal.domain.model.TagWithCount
import com.chronicle.journal.domain.model.ThemeMode
import java.io.InputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow

sealed interface RepoResult<out T> {
    data class Success<T>(val value: T) : RepoResult<T>
    data class Failure(val error: ChronicleError) : RepoResult<Nothing>
}

data class SaveEntryRequest(
    val existingEntryId: ChronicleId?,
    val activeDraftId: ChronicleId?,
    val title: String?,
    val markdownBody: String,
    val entryType: EntryType,
    val spaceId: String = "personal",
    val occurredDate: LocalDate,
    val occurredTime: LocalTime?,
    val occurredZoneId: ZoneId,
    val templateId: ChronicleId?,
    val templateVersion: Int?,
    val expectedVersion: Long?,
)

data class SaveDraftRequest(
    val draftId: ChronicleId,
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
)

interface JournalRepository {
    fun observeRecentPublished(limit: Int = 20, spaceId: String? = null): Flow<List<JournalEntry>>
    fun observeAllPublished(spaceId: String? = null): Flow<List<JournalEntry>>
    fun observeByChapter(chapterId: ChronicleId): Flow<List<JournalEntry>>
    fun observeByCollection(collectionId: ChronicleId): Flow<List<JournalEntry>>
    fun observeArchived(): Flow<List<JournalEntry>>
    fun observeTrashed(): Flow<List<JournalEntry>>
    fun observeFavorites(): Flow<List<JournalEntry>>
    fun observeBookmarks(): Flow<List<JournalEntry>>
    fun observeByCategory(categoryId: ChronicleId): Flow<List<JournalEntry>>
    fun observeByTag(tagId: ChronicleId): Flow<List<JournalEntry>>
    fun observeEntry(id: ChronicleId): Flow<JournalEntry?>
    suspend fun getEntry(id: ChronicleId): JournalEntry?
    suspend fun saveAndPublishEntry(request: SaveEntryRequest): RepoResult<JournalEntry>
    suspend fun moveEntryToSpace(entryId: ChronicleId, spaceId: String): RepoResult<Unit>

    // F06: Revision history
    fun observeRevisions(entryId: ChronicleId): Flow<List<EntryRevision>>
    suspend fun setRevisionPinned(revisionId: ChronicleId, isPinned: Boolean): RepoResult<Unit>
    suspend fun restoreRevision(
        entryId: ChronicleId,
        revisionId: ChronicleId,
        discardPendingDraft: Boolean = false,
    ): RepoResult<JournalEntry>

    // F08: Favourites & Bookmarks
    suspend fun setFavorite(entryId: ChronicleId, isFavorite: Boolean): RepoResult<Unit>
    suspend fun setBookmark(entryId: ChronicleId, isBookmarked: Boolean): RepoResult<Unit>

    // F10: Archive, Trash, Recovery & Permanent Deletion
    suspend fun archiveEntry(entryId: ChronicleId): RepoResult<Unit>
    suspend fun unarchiveEntry(entryId: ChronicleId): RepoResult<Unit>
    suspend fun moveToTrash(entryId: ChronicleId): RepoResult<Unit>
    suspend fun restoreFromTrash(entryId: ChronicleId): RepoResult<Unit>
    suspend fun permanentlyDeleteEntry(entryId: ChronicleId): RepoResult<Unit>
    suspend fun emptyTrash(): RepoResult<Int>
    suspend fun countEntriesExpiringUnder(retentionDays: Int): Int
    suspend fun purgeExpiredTrash(retentionDays: Int): RepoResult<Int>

    // F04: Drafts
    fun observeDrafts(): Flow<List<JournalDraft>>
    suspend fun getDraft(id: ChronicleId): JournalDraft?
    suspend fun getDraftForEntry(entryId: ChronicleId): JournalDraft?
    suspend fun saveDraft(request: SaveDraftRequest): RepoResult<JournalDraft>
    suspend fun discardDraft(draftId: ChronicleId): RepoResult<Unit>
}

interface OrganizationRepository {
    fun observeTagsWithCounts(): Flow<List<TagWithCount>>
    fun observeTagsForEntry(entryId: ChronicleId): Flow<List<Tag>>
    suspend fun createTag(name: String): RepoResult<Tag>
    suspend fun renameTag(tagId: ChronicleId, newName: String): RepoResult<Tag>
    suspend fun deleteTag(tagId: ChronicleId): RepoResult<Unit>
    suspend fun setEntryTag(entryId: ChronicleId, tagId: ChronicleId, assigned: Boolean): RepoResult<Unit>

    fun observeCategoriesWithCounts(): Flow<List<CategoryWithCount>>
    suspend fun getCategory(categoryId: ChronicleId): Category?
    suspend fun createCategory(name: String): RepoResult<Category>
    suspend fun renameCategory(categoryId: ChronicleId, newName: String): RepoResult<Category>
    suspend fun deleteCategory(categoryId: ChronicleId): RepoResult<Unit>
    suspend fun setEntryCategory(entryId: ChronicleId, categoryId: ChronicleId?): RepoResult<Unit>
}

interface SpaceRepository {
    fun observeSpaces(): Flow<List<JournalSpace>>
}

interface ChapterRepository {
    fun observeChaptersWithCounts(): Flow<List<ChapterWithCount>>
    fun observeChapter(chapterId: ChronicleId): Flow<Chapter?>
    fun observeSubchapters(parentChapterId: ChronicleId): Flow<List<Chapter>>
    fun observeChaptersForEntry(entryId: ChronicleId): Flow<List<Chapter>>
    suspend fun getChapter(chapterId: ChronicleId): Chapter?
    suspend fun createChapter(
        title: String,
        description: String,
        startDate: LocalDate,
        endDate: LocalDate?,
        parentChapterId: ChronicleId?,
    ): RepoResult<Chapter>
    suspend fun updateChapter(
        chapterId: ChronicleId,
        title: String,
        description: String,
        startDate: LocalDate,
        endDate: LocalDate?,
        parentChapterId: ChronicleId?,
    ): RepoResult<Chapter>
    suspend fun deleteChapter(chapterId: ChronicleId, reparentToGrandparent: Boolean = false): RepoResult<Unit>
    suspend fun setEntryChapter(entryId: ChronicleId, chapterId: ChronicleId, assigned: Boolean): RepoResult<Unit>
    suspend fun setChapterCover(
        chapterId: ChronicleId,
        openInputStream: () -> InputStream?,
        declaredMimeType: String?,
    ): RepoResult<Chapter>
    suspend fun removeChapterCover(chapterId: ChronicleId): RepoResult<Unit>
    suspend fun getCoverAttachment(attachmentId: ChronicleId): ManagedAttachment?
    suspend fun readCoverThumbnailBytes(attachment: ManagedAttachment): ByteArray?
}

interface CollectionRepository {
    fun observeCollectionsWithCounts(): Flow<List<CollectionWithCount>>
    fun observeCollectionsForEntry(entryId: ChronicleId): Flow<List<JournalCollection>>
    suspend fun createCollection(title: String, description: String): RepoResult<JournalCollection>
    suspend fun updateCollection(
        collectionId: ChronicleId,
        title: String,
        description: String,
    ): RepoResult<JournalCollection>
    suspend fun deleteCollection(collectionId: ChronicleId): RepoResult<Unit>
    suspend fun setEntryCollection(
        entryId: ChronicleId,
        collectionId: ChronicleId,
        assigned: Boolean,
    ): RepoResult<Unit>
}

interface TemplateRepository {
    fun observeTemplates(): Flow<List<JournalTemplate>>
    suspend fun getTemplate(id: ChronicleId): JournalTemplate?
    suspend fun createTemplate(
        name: String,
        defaultEntryType: EntryType,
        markdownContent: String,
        prompts: List<String>,
    ): RepoResult<JournalTemplate>
    suspend fun updateTemplate(
        id: ChronicleId,
        name: String,
        defaultEntryType: EntryType,
        markdownContent: String,
        prompts: List<String>,
    ): RepoResult<JournalTemplate>
    suspend fun deleteTemplate(id: ChronicleId): RepoResult<Unit>
}

interface PreferencesRepository {
    val preferences: Flow<AppPreferences>
    suspend fun setThemeMode(mode: ThemeMode)
    suspend fun setDynamicColorEnabled(enabled: Boolean)
    suspend fun setDefaultEditorMode(mode: EditorMode)
    suspend fun setTrashRetentionDays(days: Int?)
    suspend fun setSelectedSpaceFilter(filter: SpaceFilter)
    suspend fun setLocationTaggingEnabled(enabled: Boolean)
    suspend fun setPreferPreciseLocation(enabled: Boolean)
    suspend fun setDefaultPlaybackSpeed(speed: Float)
    suspend fun setPreferredTranscriptionLanguage(language: String)
    suspend fun setMemoriesEnabled(enabled: Boolean)
}

interface AttachmentRepository {
    fun observeEntryAttachments(entryId: ChronicleId): Flow<List<EntryAttachment>>
    fun observeDraftAttachments(draftId: ChronicleId): Flow<List<EntryAttachment>>
    suspend fun getEntryAttachments(entryId: ChronicleId): List<EntryAttachment>
    suspend fun getDraftAttachments(draftId: ChronicleId): List<EntryAttachment>

    suspend fun ensureDraftAttachmentsInitialized(draftId: ChronicleId, entryId: ChronicleId?)

    suspend fun importPhotoToDraft(
        draftId: ChronicleId,
        openInputStream: () -> InputStream?,
        declaredMimeType: String?,
        originalFileName: String?,
    ): RepoResult<EntryAttachment>

    suspend fun importDocumentToDraft(
        draftId: ChronicleId,
        openInputStream: () -> InputStream?,
        declaredMimeType: String?,
        originalFileName: String?,
    ): RepoResult<EntryAttachment>

    suspend fun importAudioToDraft(
        draftId: ChronicleId,
        openInputStream: () -> InputStream?,
        declaredMimeType: String?,
        originalFileName: String?,
        durationMs: Long?,
        sampleRateHz: Int?,
        codec: String?,
    ): RepoResult<EntryAttachment>

    suspend fun attachSealedRecordingToDraft(
        draftId: ChronicleId,
        recordingId: ChronicleId,
        stagedFile: java.io.File,
        originalFileName: String,
        durationMs: Long,
        sampleRateHz: Int,
        codec: String,
    ): RepoResult<EntryAttachment>

    suspend fun removeDraftAttachment(draftId: ChronicleId, attachmentId: ChronicleId): RepoResult<Unit>
    suspend fun reorderDraftAttachments(draftId: ChronicleId, orderedIds: List<ChronicleId>): RepoResult<Unit>
    suspend fun updateDraftCaption(draftId: ChronicleId, attachmentId: ChronicleId, caption: String?): RepoResult<Unit>
    suspend fun updateDraftLabel(draftId: ChronicleId, attachmentId: ChronicleId, label: String?): RepoResult<Unit>

    suspend fun updateEntryCaption(entryId: ChronicleId, attachmentId: ChronicleId, caption: String?): RepoResult<Unit>
    suspend fun updateEntryLabel(entryId: ChronicleId, attachmentId: ChronicleId, label: String?): RepoResult<Unit>
    suspend fun reorderEntryAttachments(entryId: ChronicleId, orderedIds: List<ChronicleId>): RepoResult<Unit>
    suspend fun removeEntryAttachment(entryId: ChronicleId, attachmentId: ChronicleId): RepoResult<Unit>

    suspend fun saveTranscript(
        attachmentId: ChronicleId,
        transcriptText: String,
        language: String,
        status: String,
    ): RepoResult<Unit>

    fun observeAudioBookmarks(attachmentId: ChronicleId): Flow<List<AudioBookmark>>
    suspend fun addAudioBookmark(attachmentId: ChronicleId, positionMs: Long, label: String?): RepoResult<AudioBookmark>
    suspend fun updateAudioBookmarkLabel(bookmarkId: ChronicleId, label: String?): RepoResult<Unit>
    suspend fun deleteAudioBookmark(bookmarkId: ChronicleId): RepoResult<Unit>

    suspend fun readThumbnailBytes(attachment: EntryAttachment): ByteArray?
    suspend fun readOriginalImageBytes(attachment: EntryAttachment): ByteArray?
}

interface LocationRepository {
    fun observeEntryLocation(entryId: ChronicleId): Flow<EntryLocation?>
    fun observeDraftLocation(draftId: ChronicleId): Flow<EntryLocation?>
    suspend fun getDraftLocation(draftId: ChronicleId): EntryLocation?
    suspend fun setDraftLocation(draftId: ChronicleId, location: EntryLocation?): RepoResult<Unit>
    suspend fun setEntryLocation(entryId: ChronicleId, location: EntryLocation?): RepoResult<Unit>
}

interface ReflectionRepository {
    fun observeReflections(kind: ReflectionKind? = null, spaceId: String? = null): Flow<List<ReflectionSummary>>
    fun observeForEntry(entryId: ChronicleId): Flow<ReflectionSummary?>
    suspend fun findByKindAndPeriod(kind: ReflectionKind, periodStartDate: LocalDate): ReflectionSummary?
    suspend fun saveReflectionMetadata(
        entryId: ChronicleId,
        kind: ReflectionKind,
        periodStartDate: LocalDate,
        periodEndDate: LocalDate,
        systemTemplateId: String?,
        templateTitleSnapshot: String?,
        referencedEntryIds: List<ChronicleId>,
        isCompleted: Boolean,
    ): RepoResult<Unit>
    suspend fun getEntriesInPeriod(startDate: LocalDate, endDate: LocalDate, limit: Int = 50): List<JournalEntry>
    fun observeEntryCountOnDate(date: LocalDate): Flow<Int>
}

interface LessonRepository {
    fun observeLessons(spaceId: String? = null, categoryId: ChronicleId? = null): Flow<List<Lesson>>
    fun observeLessonsForEntry(entryId: ChronicleId): Flow<List<Lesson>>
    fun observeLesson(lessonId: ChronicleId): Flow<Lesson?>
    fun observeTagsForLesson(lessonId: ChronicleId): Flow<List<Tag>>
    suspend fun getLesson(lessonId: ChronicleId): Lesson?
    suspend fun saveLesson(
        existingId: ChronicleId?,
        title: String,
        description: String,
        contextText: String?,
        practicalTakeaway: String?,
        sourceEntryId: ChronicleId?,
        sourceRevisionId: ChronicleId?,
        sourceExcerpt: String?,
        categoryId: ChronicleId?,
        spaceId: String,
        isFavorite: Boolean,
        tagIds: List<ChronicleId>,
    ): RepoResult<Lesson>
    suspend fun setFavorite(lessonId: ChronicleId, isFavorite: Boolean): RepoResult<Unit>
    suspend fun deleteLesson(lessonId: ChronicleId): RepoResult<Unit>
}

interface DecisionRepository {
    fun observeDecisions(spaceId: String? = null, status: DecisionStatus? = null): Flow<List<DecisionRecord>>
    fun observeDecision(decisionId: ChronicleId): Flow<DecisionRecord?>
    fun observeReviewsForDecision(decisionId: ChronicleId): Flow<List<DecisionReview>>
    fun observeScheduledReviews(): Flow<List<DecisionReview>>
    fun observeTagsForDecision(decisionId: ChronicleId): Flow<List<Tag>>
    suspend fun getDecision(decisionId: ChronicleId): DecisionRecord?
    suspend fun createDecision(
        entryId: ChronicleId?,
        title: String,
        decisionDate: LocalDate,
        contextStatement: String,
        alternatives: List<String>,
        chosenOption: String,
        rationale: String,
        assumptions: String?,
        expectedOutcome: String?,
        risks: String?,
        confidenceLevel: Int?,
        status: DecisionStatus,
        categoryId: ChronicleId?,
        spaceId: String,
        tagIds: List<ChronicleId>,
    ): RepoResult<DecisionRecord>
    suspend fun updateDecisionStatus(decisionId: ChronicleId, status: DecisionStatus): RepoResult<Unit>
    suspend fun scheduleReview(decisionId: ChronicleId, scheduledDate: LocalDate): RepoResult<DecisionReview>
    suspend fun rescheduleReview(reviewId: ChronicleId, newDate: LocalDate): RepoResult<DecisionReview>
    suspend fun cancelReview(reviewId: ChronicleId): RepoResult<Unit>
    suspend fun completeReview(
        reviewId: ChronicleId,
        observedOutcome: String,
        outcomeComparison: String?,
        assumptionsOutcome: String?,
        lessonsLearned: String?,
        decisionRemainsAppropriate: Boolean?,
        followUpAction: String?,
        sourceEntryIds: List<ChronicleId>,
    ): RepoResult<DecisionReview>
    suspend fun deleteDecision(decisionId: ChronicleId): RepoResult<Unit>
}

interface FutureLetterRepository {
    fun observeLetters(spaceId: String? = null): Flow<List<FutureLetter>>
    fun observeLetter(letterId: ChronicleId): Flow<FutureLetter?>
    suspend fun getLetterByEntryId(entryId: ChronicleId): FutureLetter?
    suspend fun reconcileAvailability(today: LocalDate): Int
    suspend fun sealOrUpdateLetter(
        entryId: ChronicleId,
        titleSnapshot: String?,
        writtenDate: LocalDate,
        revealDate: LocalDate,
        spaceId: String,
        sealNow: Boolean,
    ): RepoResult<FutureLetter>
    suspend fun openLetter(letterId: ChronicleId, today: LocalDate, allowEarlyOpen: Boolean): RepoResult<FutureLetter>
    suspend fun saveFollowUpNote(letterId: ChronicleId, note: String?): RepoResult<Unit>
    suspend fun deleteLetter(letterId: ChronicleId): RepoResult<Unit>
}

interface SearchAndAnalyticsRepository {
    suspend fun getTimelinePage(
        spaceId: String?,
        sortOrder: TimelineSortOrder,
        limit: Int,
        offset: Int,
        entryType: EntryType? = null,
        chapterId: ChronicleId? = null,
    ): List<JournalEntry>

    suspend fun getMonthlyCalendarCounts(yearMonth: java.time.YearMonth, spaceId: String?): List<CalendarDayCount>
    suspend fun getEntriesForDate(date: LocalDate, spaceId: String?): List<JournalEntry>

    suspend fun getOnThisDayMemories(today: LocalDate): List<OnThisDayMemory>
    suspend fun getRandomEligibleMemory(today: LocalDate, recentIds: Set<ChronicleId>): JournalEntry?
    suspend fun setExcludeFromMemories(entryId: ChronicleId, excluded: Boolean): RepoResult<Unit>

    suspend fun search(query: String, filters: SearchFilterState, limit: Int = 50, offset: Int = 0): List<SearchResultItem>
    suspend fun rebuildSearchIndex()

    suspend fun getWritingActivityForYear(year: Int, spaceId: String?): List<WritingActivityDay>
    suspend fun getJournalStatistics(today: LocalDate, spaceId: String?): JournalStatistics
    suspend fun getChapterStatistics(chapterId: ChronicleId, includeDescendants: Boolean): ChapterStatistics?
    suspend fun getTagAnalytics(spaceId: String?): List<TagAnalyticsItem>
    suspend fun getCategoryAnalytics(spaceId: String?): List<CategoryAnalyticsItem>
}
