package com.chronicle.journal.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.Chapter
import com.chronicle.journal.domain.model.ChapterWithCount
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.JournalDraft
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.model.JournalTemplate
import com.chronicle.journal.domain.model.ManagedAttachment
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.ThemeMode
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveDraftRequest
import com.chronicle.journal.domain.repository.SaveEntryRequest
import com.chronicle.journal.domain.repository.TemplateRepository
import com.chronicle.journal.feature.main.ChronicleHomeShell
import com.chronicle.journal.ui.theme.ChronicleTheme
import java.io.InputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class MainScreenTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun setup() {
        composeTestRule.setContent {
            ChronicleTheme {
                ChronicleHomeShell(
                    journalRepository = EmptyJournalRepo,
                    templateRepository = EmptyTemplateRepo,
                    preferencesRepository = EmptyPrefsRepo,
                    chapterRepository = EmptyChapterRepo,
                    clockProvider = FixedClock,
                    onNewBlankEntry = {},
                    onNewFromTemplate = {},
                    onResumeDraft = {},
                    onOpenEntry = {},
                    onOpenChapter = {},
                    onOpenTemplates = {},
                    onOpenFavorites = {},
                    onOpenBookmarks = {},
                    onOpenTags = {},
                    onOpenCategories = {},
                    onOpenCollections = {},
                    onOpenArchive = {},
                    onOpenTrash = {},
                    onOpenSettings = {},
                )
            }
        }
    }

    @Test
    fun primaryDestinations_andEmptyState_areDisplayed() {
        composeTestRule.onAllNodesWithText("Today")[0].assertExists()
        composeTestRule.onNodeWithText("Timeline").assertExists()
        composeTestRule.onNodeWithText("Create").assertExists()
        composeTestRule.onNodeWithText("Chapters").assertExists()
        composeTestRule.onNodeWithText("Library").assertExists()
        composeTestRule.onNodeWithText("Your Chronicle begins here").assertExists()
    }
}

private object FixedClock : ClockProvider {
    override val clock: Clock = Clock.fixed(Instant.parse("2026-11-27T10:00:00Z"), ZoneId.of("UTC"))
    override val zoneId: ZoneId = ZoneId.of("UTC")
}

private object EmptyPrefsRepo : PreferencesRepository {
    override val preferences: Flow<AppPreferences> = flowOf(AppPreferences())
    override suspend fun setThemeMode(mode: ThemeMode) = Unit
    override suspend fun setDynamicColorEnabled(enabled: Boolean) = Unit
    override suspend fun setDefaultEditorMode(mode: EditorMode) = Unit
    override suspend fun setTrashRetentionDays(days: Int?) = Unit
    override suspend fun setSelectedSpaceFilter(filter: SpaceFilter) = Unit
    override suspend fun setLocationTaggingEnabled(enabled: Boolean) = Unit
    override suspend fun setPreferPreciseLocation(enabled: Boolean) = Unit
    override suspend fun setDefaultPlaybackSpeed(speed: Float) = Unit
    override suspend fun setPreferredTranscriptionLanguage(language: String) = Unit
    override suspend fun setMemoriesEnabled(enabled: Boolean) = Unit
}

private object EmptyChapterRepo : ChapterRepository {
    override fun observeChaptersWithCounts(): Flow<List<ChapterWithCount>> = flowOf(emptyList())
    override fun observeChapter(chapterId: ChronicleId): Flow<Chapter?> = flowOf(null)
    override fun observeSubchapters(parentChapterId: ChronicleId): Flow<List<Chapter>> = flowOf(emptyList())
    override fun observeChaptersForEntry(entryId: ChronicleId): Flow<List<Chapter>> = flowOf(emptyList())
    override suspend fun getChapter(chapterId: ChronicleId): Chapter? = null
    override suspend fun createChapter(title: String, description: String, startDate: LocalDate, endDate: LocalDate?, parentChapterId: ChronicleId?): RepoResult<Chapter> = error("Unused")
    override suspend fun updateChapter(chapterId: ChronicleId, title: String, description: String, startDate: LocalDate, endDate: LocalDate?, parentChapterId: ChronicleId?): RepoResult<Chapter> = error("Unused")
    override suspend fun deleteChapter(chapterId: ChronicleId, reparentToGrandparent: Boolean): RepoResult<Unit> = RepoResult.Success(Unit)
    override suspend fun setEntryChapter(entryId: ChronicleId, chapterId: ChronicleId, assigned: Boolean): RepoResult<Unit> = RepoResult.Success(Unit)
    override suspend fun setChapterCover(chapterId: ChronicleId, openInputStream: () -> InputStream?, declaredMimeType: String?): RepoResult<Chapter> = error("Unused")
    override suspend fun removeChapterCover(chapterId: ChronicleId): RepoResult<Unit> = RepoResult.Success(Unit)
    override suspend fun getCoverAttachment(attachmentId: ChronicleId): ManagedAttachment? = null
    override suspend fun readCoverThumbnailBytes(attachment: ManagedAttachment): ByteArray? = null
}

private object EmptyJournalRepo : JournalRepository {
    override fun observeRecentPublished(limit: Int, spaceId: String?): Flow<List<JournalEntry>> = flowOf(emptyList())
    override fun observeAllPublished(spaceId: String?): Flow<List<JournalEntry>> = flowOf(emptyList())
    override fun observeArchived(): Flow<List<JournalEntry>> = flowOf(emptyList())
    override fun observeTrashed(): Flow<List<JournalEntry>> = flowOf(emptyList())
    override fun observeFavorites(): Flow<List<JournalEntry>> = flowOf(emptyList())
    override fun observeBookmarks(): Flow<List<JournalEntry>> = flowOf(emptyList())
    override fun observeByCategory(categoryId: ChronicleId): Flow<List<JournalEntry>> = flowOf(emptyList())
    override fun observeByTag(tagId: ChronicleId): Flow<List<JournalEntry>> = flowOf(emptyList())
    override fun observeByChapter(chapterId: ChronicleId): Flow<List<JournalEntry>> = flowOf(emptyList())
    override fun observeByCollection(collectionId: ChronicleId): Flow<List<JournalEntry>> = flowOf(emptyList())
    override suspend fun moveEntryToSpace(entryId: ChronicleId, spaceId: String): RepoResult<Unit> = RepoResult.Success(Unit)
    override fun observeEntry(id: ChronicleId): Flow<JournalEntry?> = flowOf(null)
    override suspend fun getEntry(id: ChronicleId): JournalEntry? = null
    override suspend fun saveAndPublishEntry(request: SaveEntryRequest): RepoResult<JournalEntry> =
        error("Unused")
    override fun observeRevisions(entryId: ChronicleId): Flow<List<com.chronicle.journal.domain.model.EntryRevision>> = flowOf(emptyList())
    override suspend fun setRevisionPinned(revisionId: ChronicleId, isPinned: Boolean): RepoResult<Unit> = RepoResult.Success(Unit)
    override suspend fun restoreRevision(entryId: ChronicleId, revisionId: ChronicleId, discardPendingDraft: Boolean): RepoResult<JournalEntry> = error("Unused")
    override suspend fun setFavorite(entryId: ChronicleId, isFavorite: Boolean): RepoResult<Unit> = RepoResult.Success(Unit)
    override suspend fun setBookmark(entryId: ChronicleId, isBookmarked: Boolean): RepoResult<Unit> = RepoResult.Success(Unit)
    override suspend fun archiveEntry(entryId: ChronicleId): RepoResult<Unit> = RepoResult.Success(Unit)
    override suspend fun unarchiveEntry(entryId: ChronicleId): RepoResult<Unit> = RepoResult.Success(Unit)
    override suspend fun moveToTrash(entryId: ChronicleId): RepoResult<Unit> = RepoResult.Success(Unit)
    override suspend fun restoreFromTrash(entryId: ChronicleId): RepoResult<Unit> = RepoResult.Success(Unit)
    override suspend fun permanentlyDeleteEntry(entryId: ChronicleId): RepoResult<Unit> = RepoResult.Success(Unit)
    override suspend fun emptyTrash(): RepoResult<Int> = RepoResult.Success(0)
    override suspend fun countEntriesExpiringUnder(retentionDays: Int): Int = 0
    override suspend fun purgeExpiredTrash(retentionDays: Int): RepoResult<Int> = RepoResult.Success(0)
    override fun observeDrafts(): Flow<List<JournalDraft>> = flowOf(emptyList())
    override suspend fun getDraft(id: ChronicleId): JournalDraft? = null
    override suspend fun getDraftForEntry(entryId: ChronicleId): JournalDraft? = null
    override suspend fun saveDraft(request: SaveDraftRequest): RepoResult<JournalDraft> = error("Unused")
    override suspend fun discardDraft(draftId: ChronicleId): RepoResult<Unit> = RepoResult.Success(Unit)
}

private object EmptyTemplateRepo : TemplateRepository {
    override fun observeTemplates(): Flow<List<JournalTemplate>> = flowOf(emptyList())
    override suspend fun getTemplate(id: ChronicleId): JournalTemplate? = null
    override suspend fun createTemplate(
        name: String,
        defaultEntryType: EntryType,
        markdownContent: String,
        prompts: List<String>,
    ): RepoResult<JournalTemplate> = error("Unused")
    override suspend fun updateTemplate(
        id: ChronicleId,
        name: String,
        defaultEntryType: EntryType,
        markdownContent: String,
        prompts: List<String>,
    ): RepoResult<JournalTemplate> = error("Unused")
    override suspend fun deleteTemplate(id: ChronicleId): RepoResult<Unit> = RepoResult.Success(Unit)
}
