package com.chronicle.journal.feature.editor

import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.EntryStatus
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.JournalDraft
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.model.JournalTemplate
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.ThemeMode
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveDraftRequest
import com.chronicle.journal.domain.repository.SaveEntryRequest
import com.chronicle.journal.domain.repository.TemplateRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTest {
    private val testDispatcher = StandardTestDispatcher()
    private val fixedInstant = Instant.parse("2026-11-27T10:00:00Z")
    private val clockProvider = object : ClockProvider {
        override val clock: Clock = Clock.fixed(fixedInstant, ZoneId.of("UTC"))
        override val zoneId: ZoneId = ZoneId.of("Asia/Kolkata")
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun autosave_debouncesAndExplicitSaveCleansUpDraft() = runTest {
        val journalRepo = FakeJournalRepository(clockProvider)
        val templateRepo = FakeTemplateRepository(clockProvider)
        val prefsRepo = FakePreferencesRepository()

        val vm = EditorViewModel(
            journalRepository = journalRepo,
            templateRepository = templateRepo,
            preferencesRepository = prefsRepo,
            clockProvider = clockProvider,
            initialEntryId = null,
            initialDraftId = null,
            initialTemplateId = null,
            initialEntryTypeId = null,
        )
        advanceUntilIdle()

        vm.onTitleChanged("Field Exercise")
        vm.onMarkdownBodyChanged("Observed leadership under pressure.")
        advanceTimeBy(EditorViewModel.AUTOSAVE_DEBOUNCE_MS + 50L)
        advanceUntilIdle()

        assertEquals(AutosaveStatus.SAVED, vm.uiState.value.autosaveStatus)
        assertEquals(1, journalRepo.draftsCount())

        // Backdate occurrence to 5 years ago without changing createdAtUtc
        val historicalDate = LocalDate.of(2021, 11, 27)
        vm.onOccurredDateChanged(historicalDate)

        var publishedId: ChronicleId? = null
        vm.saveAndPublish { publishedId = it }
        advanceUntilIdle()

        val saved = journalRepo.getEntry(publishedId!!)!!
        assertEquals("Field Exercise", saved.title)
        assertEquals(historicalDate, saved.occurredDate)
        assertEquals(fixedInstant, saved.createdAtUtc)
        assertEquals(0, journalRepo.draftsCount())
    }

    @Test
    fun autosaveFailure_reportsFailedWithoutFalselyClaimingSaved() = runTest {
        val journalRepo = FakeJournalRepository(clockProvider, failDraftSaves = true)
        val vm = EditorViewModel(
            journalRepository = journalRepo,
            templateRepository = FakeTemplateRepository(clockProvider),
            preferencesRepository = FakePreferencesRepository(),
            clockProvider = clockProvider,
            initialEntryId = null,
            initialDraftId = null,
            initialTemplateId = null,
            initialEntryTypeId = null,
        )
        advanceUntilIdle()

        vm.switchEditorMode(EditorMode.MARKDOWN)
        vm.onMarkdownBodyChanged("Unsaved text")
        advanceTimeBy(EditorViewModel.AUTOSAVE_DEBOUNCE_MS + 50L)
        advanceUntilIdle()

        assertEquals(AutosaveStatus.FAILED, vm.uiState.value.autosaveStatus)
        assertTrue(vm.uiState.value.errorMessage != null)
    }

    @Test
    fun templateInitialization_createsIndependentEntryAndPreservesOrigin() = runTest {
        val journalRepo = FakeJournalRepository(clockProvider)
        val templateRepo = FakeTemplateRepository(clockProvider)
        val template = (templateRepo.createTemplate(
            name = "After Action Review",
            defaultEntryType = EntryType.PROFESSIONAL_REFLECTION,
            markdownContent = "## Context",
            prompts = listOf("What worked?"),
        ) as RepoResult.Success).value

        val vm = EditorViewModel(
            journalRepository = journalRepo,
            templateRepository = templateRepo,
            preferencesRepository = FakePreferencesRepository(),
            clockProvider = clockProvider,
            initialEntryId = null,
            initialDraftId = null,
            initialTemplateId = template.id.value,
            initialEntryTypeId = null,
        )
        advanceUntilIdle()

        assertEquals(EntryType.PROFESSIONAL_REFLECTION, vm.uiState.value.entryType)
        assertTrue(vm.uiState.value.markdownBody.contains("## Context"))
        assertTrue(vm.uiState.value.markdownBody.contains("## What worked?"))

        // Modifying and deleting template must not affect saved entry
        var savedId: ChronicleId? = null
        vm.saveAndPublish { savedId = it }
        advanceUntilIdle()
        templateRepo.deleteTemplate(template.id)

        val savedEntry = journalRepo.getEntry(savedId!!)!!
        assertTrue(savedEntry.markdownBody.contains("## Context"))
        assertNull(templateRepo.getTemplate(template.id))
    }
}

private class FakeJournalRepository(
    private val clockProvider: ClockProvider,
    private val failDraftSaves: Boolean = false,
) : JournalRepository {
    private val entries = MutableStateFlow<Map<ChronicleId, JournalEntry>>(emptyMap())
    private val drafts = MutableStateFlow<Map<ChronicleId, JournalDraft>>(emptyMap())

    fun draftsCount(): Int = drafts.value.size

    override fun observeRecentPublished(limit: Int, spaceId: String?): Flow<List<JournalEntry>> =
        entries.map { map ->
            map.values.filter { spaceId == null || it.spaceId == spaceId }.take(limit)
        }

    override fun observeAllPublished(spaceId: String?): Flow<List<JournalEntry>> =
        entries.map { map ->
            map.values.filter { spaceId == null || it.spaceId == spaceId }
        }

    override fun observeArchived(): Flow<List<JournalEntry>> = kotlinx.coroutines.flow.flowOf(emptyList())
    override fun observeTrashed(): Flow<List<JournalEntry>> = kotlinx.coroutines.flow.flowOf(emptyList())
    override fun observeFavorites(): Flow<List<JournalEntry>> = kotlinx.coroutines.flow.flowOf(emptyList())
    override fun observeBookmarks(): Flow<List<JournalEntry>> = kotlinx.coroutines.flow.flowOf(emptyList())
    override fun observeByCategory(categoryId: ChronicleId): Flow<List<JournalEntry>> = kotlinx.coroutines.flow.flowOf(emptyList())
    override fun observeByTag(tagId: ChronicleId): Flow<List<JournalEntry>> = kotlinx.coroutines.flow.flowOf(emptyList())
    override fun observeByChapter(chapterId: ChronicleId): Flow<List<JournalEntry>> = kotlinx.coroutines.flow.flowOf(emptyList())
    override fun observeByCollection(collectionId: ChronicleId): Flow<List<JournalEntry>> = kotlinx.coroutines.flow.flowOf(emptyList())
    override suspend fun moveEntryToSpace(entryId: ChronicleId, spaceId: String): RepoResult<Unit> = RepoResult.Success(Unit)
    override fun observeEntry(id: ChronicleId): Flow<JournalEntry?> =
        entries.map { it[id] }

    override suspend fun getEntry(id: ChronicleId): JournalEntry? = entries.value[id]
    override fun observeRevisions(entryId: ChronicleId): Flow<List<com.chronicle.journal.domain.model.EntryRevision>> =
        kotlinx.coroutines.flow.flowOf(emptyList())
    override suspend fun setRevisionPinned(revisionId: ChronicleId, isPinned: Boolean): RepoResult<Unit> =
        RepoResult.Success(Unit)
    override suspend fun restoreRevision(entryId: ChronicleId, revisionId: ChronicleId, discardPendingDraft: Boolean): RepoResult<JournalEntry> =
        error("Unused")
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

    override suspend fun saveAndPublishEntry(request: SaveEntryRequest): RepoResult<JournalEntry> {
        val now = clockProvider.nowInstant()
        val id = request.existingEntryId ?: ChronicleId.random()
        val existing = entries.value[id]
        val saved = JournalEntry(
            id = id,
            title = request.title?.trim()?.takeIf { it.isNotEmpty() },
            markdownBody = request.markdownBody,
            entryType = request.entryType,
            occurredDate = request.occurredDate,
            occurredTime = request.occurredTime,
            occurredZoneId = request.occurredZoneId,
            createdAtUtc = existing?.createdAtUtc ?: now,
            updatedAtUtc = now,
            publishedAtUtc = existing?.publishedAtUtc ?: now,
            status = EntryStatus.PUBLISHED,
            templateId = request.templateId,
            templateVersion = request.templateVersion,
            version = (existing?.version ?: 0L) + 1L,
        )
        entries.value = entries.value + (id to saved)
        request.activeDraftId?.let { drafts.value = drafts.value - it }
        return RepoResult.Success(saved)
    }

    override fun observeDrafts(): Flow<List<JournalDraft>> = drafts.map { it.values.toList() }
    override suspend fun getDraft(id: ChronicleId): JournalDraft? = drafts.value[id]
    override suspend fun getDraftForEntry(entryId: ChronicleId): JournalDraft? =
        drafts.value.values.firstOrNull { it.entryId == entryId }

    override suspend fun saveDraft(request: SaveDraftRequest): RepoResult<JournalDraft> {
        if (failDraftSaves) return RepoResult.Failure(ChronicleError.DatabaseFailure())
        val draft = JournalDraft(
            id = request.draftId,
            entryId = request.entryId,
            title = request.title,
            markdownBody = request.markdownBody,
            entryType = request.entryType,
            occurredDate = request.occurredDate,
            occurredTime = request.occurredTime,
            occurredZoneId = request.occurredZoneId,
            templateId = request.templateId,
            templateVersion = request.templateVersion,
            updatedAtUtc = clockProvider.nowInstant(),
        )
        drafts.value = drafts.value + (draft.id to draft)
        return RepoResult.Success(draft)
    }

    override suspend fun discardDraft(draftId: ChronicleId): RepoResult<Unit> {
        drafts.value = drafts.value - draftId
        return RepoResult.Success(Unit)
    }
}

private class FakeTemplateRepository(
    private val clockProvider: ClockProvider,
) : TemplateRepository {
    private val templates = MutableStateFlow<Map<ChronicleId, JournalTemplate>>(emptyMap())

    override fun observeTemplates(): Flow<List<JournalTemplate>> = templates.map { it.values.toList() }
    override suspend fun getTemplate(id: ChronicleId): JournalTemplate? = templates.value[id]

    override suspend fun createTemplate(
        name: String,
        defaultEntryType: EntryType,
        markdownContent: String,
        prompts: List<String>,
    ): RepoResult<JournalTemplate> {
        val now = clockProvider.nowInstant()
        val t = JournalTemplate(
            id = ChronicleId.random(),
            name = name,
            defaultEntryType = defaultEntryType,
            latestVersion = 1,
            markdownContent = markdownContent,
            prompts = prompts,
            createdAtUtc = now,
            updatedAtUtc = now,
        )
        templates.value = templates.value + (t.id to t)
        return RepoResult.Success(t)
    }

    override suspend fun updateTemplate(
        id: ChronicleId,
        name: String,
        defaultEntryType: EntryType,
        markdownContent: String,
        prompts: List<String>,
    ): RepoResult<JournalTemplate> {
        val existing = templates.value[id] ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Missing"))
        val updated = existing.copy(
            name = name,
            defaultEntryType = defaultEntryType,
            latestVersion = existing.latestVersion + 1,
            markdownContent = markdownContent,
            prompts = prompts,
            updatedAtUtc = clockProvider.nowInstant(),
        )
        templates.value = templates.value + (id to updated)
        return RepoResult.Success(updated)
    }

    override suspend fun deleteTemplate(id: ChronicleId): RepoResult<Unit> {
        templates.value = templates.value - id
        return RepoResult.Success(Unit)
    }
}

private class FakePreferencesRepository : PreferencesRepository {
    private val state = MutableStateFlow(AppPreferences())
    override val preferences: Flow<AppPreferences> = state
    override suspend fun setThemeMode(mode: ThemeMode) { state.value = state.value.copy(themeMode = mode) }
    override suspend fun setDynamicColorEnabled(enabled: Boolean) { state.value = state.value.copy(dynamicColorEnabled = enabled) }
    override suspend fun setDefaultEditorMode(mode: EditorMode) { state.value = state.value.copy(defaultEditorMode = mode) }
    override suspend fun setTrashRetentionDays(days: Int?) { state.value = state.value.copy(trashRetentionDays = days) }
    override suspend fun setSelectedSpaceFilter(filter: SpaceFilter) { state.value = state.value.copy(selectedSpaceFilter = filter) }
    override suspend fun setLocationTaggingEnabled(enabled: Boolean) { state.value = state.value.copy(locationTaggingEnabled = enabled) }
    override suspend fun setPreferPreciseLocation(enabled: Boolean) { state.value = state.value.copy(preferPreciseLocation = enabled) }
    override suspend fun setDefaultPlaybackSpeed(speed: Float) { state.value = state.value.copy(defaultPlaybackSpeed = speed) }
    override suspend fun setPreferredTranscriptionLanguage(language: String) { state.value = state.value.copy(preferredTranscriptionLanguage = language) }
    override suspend fun setMemoriesEnabled(enabled: Boolean) { state.value = state.value.copy(memoriesEnabled = enabled) }
}
