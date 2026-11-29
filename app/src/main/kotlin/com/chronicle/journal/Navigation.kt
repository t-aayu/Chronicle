package com.chronicle.journal

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.chronicle.journal.core.common.AppDatabaseStatus
import com.chronicle.journal.core.common.ChronicleAppContainer
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.share.IncomingSharePayload
import com.chronicle.journal.feature.analytics.StatisticsScreen
import com.chronicle.journal.feature.backup.EarlyBackupRestoreScreen
import com.chronicle.journal.feature.chapters.ChapterDetailScreen
import com.chronicle.journal.feature.decisions.DecisionDetailScreen
import com.chronicle.journal.feature.decisions.DecisionJournalScreen
import com.chronicle.journal.feature.editor.EditorScreen
import com.chronicle.journal.feature.editor.EditorViewModel
import com.chronicle.journal.feature.lessons.LessonsLibraryScreen
import com.chronicle.journal.feature.letters.FutureLettersScreen
import com.chronicle.journal.feature.library.ArchiveScreen
import com.chronicle.journal.feature.library.CategoriesLibraryScreen
import com.chronicle.journal.feature.library.CollectionsLibraryScreen
import com.chronicle.journal.feature.library.EntryCollectionScreen
import com.chronicle.journal.feature.library.TagsLibraryScreen
import com.chronicle.journal.feature.library.TrashScreen
import com.chronicle.journal.feature.main.ChronicleHomeShell
import com.chronicle.journal.feature.main.DatabaseFailureScreen
import com.chronicle.journal.feature.reader.ReaderScreen
import com.chronicle.journal.feature.reflections.ReflectionsHubScreen
import com.chronicle.journal.feature.revisions.RevisionHistoryScreen
import com.chronicle.journal.feature.search.SearchScreen
import com.chronicle.journal.feature.settings.SettingsScreen
import com.chronicle.journal.feature.share.IncomingShareDialog
import com.chronicle.journal.feature.templates.TemplatesScreen
import com.chronicle.journal.feature.timeline.MilestonesScreen

@Composable
fun MainNavigation(
    container: ChronicleAppContainer,
    pendingShare: IncomingSharePayload? = null,
    onClearPendingShare: () -> Unit = {},
) {
    when (val dbStatus = container.databaseStatus) {
        is AppDatabaseStatus.Failed -> {
            DatabaseFailureScreen(error = dbStatus.error)
            return
        }
        AppDatabaseStatus.Ready -> Unit
    }

    val journalRepo = container.journalRepository ?: return
    val orgRepo = container.organizationRepository ?: return
    val templateRepo = container.templateRepository ?: return
    val spaceRepo = container.spaceRepository ?: return
    val chapterRepo = container.chapterRepository ?: return
    val collectionRepo = container.collectionRepository ?: return
    val attachmentRepo = container.attachmentRepository ?: return
    val locationRepo = container.locationRepository ?: return
    val reflectionRepo = container.reflectionRepository ?: return
    val lessonRepo = container.lessonRepository ?: return
    val decisionRepo = container.decisionRepository ?: return
    val futureLetterRepo = container.futureLetterRepository ?: return
    val searchAndAnalyticsRepo = container.searchAndAnalyticsRepository ?: return
    val backupRestoreManager = container.earlyBackupRestoreManager ?: return
    val backStack = rememberNavBackStack(HomeShellRoute)

    fun pushUnique(route: NavKey) {
        if (backStack.lastOrNull() != route) {
            backStack.add(route)
        }
    }

    NavDisplay(
        backStack = backStack,
        onBack = { backStack.removeLastOrNull() },
        entryProvider = entryProvider {
            entry<HomeShellRoute> {
                ChronicleHomeShell(
                    journalRepository = journalRepo,
                    templateRepository = templateRepo,
                    preferencesRepository = container.preferencesRepository,
                    chapterRepository = chapterRepo,
                    clockProvider = container.clockProvider,
                    reflectionRepository = reflectionRepo,
                    decisionRepository = decisionRepo,
                    futureLetterRepository = futureLetterRepo,
                    searchAndAnalyticsRepository = searchAndAnalyticsRepo,
                    onNewBlankEntry = { type -> pushUnique(EditorRoute(entryTypeId = type?.stableId)) },
                    onNewEntryForDate = { date -> pushUnique(EditorRoute(preselectedDate = date.toString())) },
                    onNewFromTemplate = { templateId -> pushUnique(EditorRoute(templateId = templateId.value)) },
                    onResumeDraft = { draftId -> pushUnique(EditorRoute(draftId = draftId.value)) },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                    onOpenChapter = { chapterId -> pushUnique(ChapterDetailRoute(chapterId = chapterId.value)) },
                    onOpenTemplates = { pushUnique(TemplatesRoute) },
                    onOpenFavorites = { pushUnique(FavoritesRoute) },
                    onOpenBookmarks = { pushUnique(BookmarksRoute) },
                    onOpenTags = { pushUnique(TagsRoute) },
                    onOpenCategories = { pushUnique(CategoriesRoute) },
                    onOpenCollections = { pushUnique(CollectionsRoute) },
                    onOpenReflections = { pushUnique(ReflectionsRoute) },
                    onOpenLessons = { pushUnique(LessonsRoute) },
                    onOpenDecisions = { pushUnique(DecisionsRoute) },
                    onOpenFutureLetters = { pushUnique(FutureLettersRoute) },
                    onOpenSearch = { pushUnique(SearchRoute) },
                    onOpenStatistics = { pushUnique(StatisticsRoute) },
                    onOpenMilestones = { pushUnique(MilestonesRoute) },
                    onOpenArchive = { pushUnique(ArchiveRoute) },
                    onOpenTrash = { pushUnique(TrashRoute) },
                    onOpenSettings = { pushUnique(SettingsRoute) },
                )
            }

            entry<EditorRoute> { route ->
                val vmKey = "editor_${route.entryId}_${route.draftId}_${route.templateId}_${route.entryTypeId}_${route.chapterId}_${route.preselectedDate}"
                val editorViewModel: EditorViewModel = viewModel(key = vmKey) {
                    EditorViewModel(
                        journalRepository = journalRepo,
                        templateRepository = templateRepo,
                        preferencesRepository = container.preferencesRepository,
                        clockProvider = container.clockProvider,
                        initialEntryId = route.entryId,
                        initialDraftId = route.draftId,
                        initialTemplateId = route.templateId,
                        initialEntryTypeId = route.entryTypeId,
                        chapterRepository = chapterRepo,
                        initialChapterId = route.chapterId,
                        attachmentRepository = attachmentRepo,
                        locationRepository = locationRepo,
                        initialPreselectedDate = route.preselectedDate,
                        searchAndAnalyticsRepository = searchAndAnalyticsRepo,
                    )
                }
                EditorScreen(
                    viewModel = editorViewModel,
                    attachmentRepository = attachmentRepo,
                    locationRepository = locationRepo,
                    preferencesRepository = container.preferencesRepository,
                    mediaStore = container.mediaStore,
                    locationCapturer = container.locationCapturer,
                    whisperTranscriber = container.whisperTranscriber,
                    onBack = { backStack.removeLastOrNull() },
                    onSaved = { savedId ->
                        backStack.removeLastOrNull()
                        if (backStack.lastOrNull() != ReaderRoute(savedId.value)) {
                            backStack.add(ReaderRoute(savedId.value))
                        }
                    },
                )
            }

            entry<ReaderRoute> { route ->
                ReaderScreen(
                    entryId = route.entryId,
                    journalRepository = journalRepo,
                    organizationRepository = orgRepo,
                    spaceRepository = spaceRepo,
                    chapterRepository = chapterRepo,
                    collectionRepository = collectionRepo,
                    attachmentRepository = attachmentRepo,
                    locationRepository = locationRepo,
                    preferencesRepository = container.preferencesRepository,
                    mediaStore = container.mediaStore,
                    whisperTranscriber = container.whisperTranscriber,
                    lessonRepository = lessonRepo,
                    searchAndAnalyticsRepository = searchAndAnalyticsRepo,
                    onBack = { backStack.removeLastOrNull() },
                    onEdit = { entryId -> pushUnique(EditorRoute(entryId = entryId.value)) },
                    onOpenRevisions = { entryId -> pushUnique(RevisionHistoryRoute(entryId = entryId.value)) },
                    onOpenChapter = { chapterId -> pushUnique(ChapterDetailRoute(chapterId = chapterId.value)) },
                )
            }

            entry<ChapterDetailRoute> { route ->
                ChapterDetailScreen(
                    chapterIdRaw = route.chapterId,
                    chapterRepository = chapterRepo,
                    journalRepository = journalRepo,
                    searchAndAnalyticsRepository = searchAndAnalyticsRepo,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                    onNewEntryInChapter = { chapterId -> pushUnique(EditorRoute(chapterId = chapterId.value)) },
                    onOpenSubchapter = { subchapterId -> pushUnique(ChapterDetailRoute(chapterId = subchapterId.value)) },
                )
            }

            entry<RevisionHistoryRoute> { route ->
                RevisionHistoryScreen(
                    entryIdRaw = route.entryId,
                    journalRepository = journalRepo,
                    onBack = { backStack.removeLastOrNull() },
                    onRestored = { backStack.removeLastOrNull() },
                )
            }

            entry<TemplatesRoute> {
                TemplatesScreen(
                    templateRepository = templateRepo,
                    onBack = { backStack.removeLastOrNull() },
                    onUseTemplate = { templateId -> pushUnique(EditorRoute(templateId = templateId.value)) },
                )
            }

            entry<FavoritesRoute> {
                EntryCollectionScreen(
                    title = "Favourites",
                    emptyMessage = "No favourite entries yet.",
                    entriesFlow = journalRepo.observeFavorites(),
                    onBack = { backStack.removeLastOrNull() },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                )
            }

            entry<BookmarksRoute> {
                EntryCollectionScreen(
                    title = "Bookmarks",
                    emptyMessage = "No bookmarked entries yet.",
                    entriesFlow = journalRepo.observeBookmarks(),
                    onBack = { backStack.removeLastOrNull() },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                )
            }

            entry<TagsRoute> {
                TagsLibraryScreen(
                    organizationRepository = orgRepo,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenTag = { tagId, tagName -> pushUnique(TagEntriesRoute(tagId.value, tagName)) },
                )
            }

            entry<CategoriesRoute> {
                CategoriesLibraryScreen(
                    organizationRepository = orgRepo,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenCategory = { catId, catName -> pushUnique(CategoryEntriesRoute(catId.value, catName)) },
                )
            }

            entry<CollectionsRoute> {
                CollectionsLibraryScreen(
                    collectionRepository = collectionRepo,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenCollection = { colId, colTitle -> pushUnique(CollectionEntriesRoute(colId.value, colTitle)) },
                )
            }

            entry<CollectionEntriesRoute> { route ->
                val colId = ChronicleId.parseOrNull(route.collectionId)
                EntryCollectionScreen(
                    title = route.collectionTitle,
                    emptyMessage = "No active or archived entries in this collection.",
                    entriesFlow = colId?.let { journalRepo.observeByCollection(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList()),
                    onBack = { backStack.removeLastOrNull() },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                )
            }

            entry<TagEntriesRoute> { route ->
                val tagId = ChronicleId.parseOrNull(route.tagId)
                EntryCollectionScreen(
                    title = "#${route.tagName}",
                    emptyMessage = "No active or archived entries with this tag.",
                    entriesFlow = tagId?.let { journalRepo.observeByTag(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList()),
                    onBack = { backStack.removeLastOrNull() },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                )
            }

            entry<CategoryEntriesRoute> { route ->
                val catId = ChronicleId.parseOrNull(route.categoryId)
                EntryCollectionScreen(
                    title = route.categoryName,
                    emptyMessage = "No active or archived entries in this category.",
                    entriesFlow = catId?.let { journalRepo.observeByCategory(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList()),
                    onBack = { backStack.removeLastOrNull() },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                )
            }

            entry<ArchiveRoute> {
                ArchiveScreen(
                    journalRepository = journalRepo,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                )
            }

            entry<TrashRoute> {
                TrashScreen(
                    journalRepository = journalRepo,
                    preferencesRepository = container.preferencesRepository,
                    clockProvider = container.clockProvider,
                    onBack = { backStack.removeLastOrNull() },
                )
            }

            entry<ReflectionsRoute> {
                ReflectionsHubScreen(
                    reflectionRepository = reflectionRepo,
                    journalRepository = journalRepo,
                    templateRepository = templateRepo,
                    clockProvider = container.clockProvider,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                    onOpenDraft = { draftId -> pushUnique(EditorRoute(draftId = draftId.value)) },
                )
            }

            entry<LessonsRoute> {
                LessonsLibraryScreen(
                    lessonRepository = lessonRepo,
                    organizationRepository = orgRepo,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenSourceEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                )
            }

            entry<DecisionsRoute> {
                DecisionJournalScreen(
                    decisionRepository = decisionRepo,
                    clockProvider = container.clockProvider,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenDecision = { decId -> pushUnique(DecisionDetailRoute(decId.value)) },
                )
            }

            entry<DecisionDetailRoute> { route ->
                DecisionDetailScreen(
                    decisionIdRaw = route.decisionId,
                    decisionRepository = decisionRepo,
                    clockProvider = container.clockProvider,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenSourceEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                )
            }

            entry<FutureLettersRoute> {
                FutureLettersScreen(
                    futureLetterRepository = futureLetterRepo,
                    journalRepository = journalRepo,
                    clockProvider = container.clockProvider,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                )
            }

            entry<SearchRoute> {
                SearchScreen(
                    searchAndAnalyticsRepository = searchAndAnalyticsRepo,
                    organizationRepository = orgRepo,
                    chapterRepository = chapterRepo,
                    collectionRepository = collectionRepo,
                    clockProvider = container.clockProvider,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                    onOpenLessons = { pushUnique(LessonsRoute) },
                    onOpenDecision = { decisionId -> pushUnique(DecisionDetailRoute(decisionId = decisionId.value)) },
                )
            }

            entry<StatisticsRoute> {
                StatisticsScreen(
                    searchAndAnalyticsRepository = searchAndAnalyticsRepo,
                    chapterRepository = chapterRepo,
                    clockProvider = container.clockProvider,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenChapter = { chapterId -> pushUnique(ChapterDetailRoute(chapterId = chapterId.value)) },
                    onOpenTagEntries = { tagId, tagName -> pushUnique(TagEntriesRoute(tagId.value, tagName)) },
                    onOpenCategoryEntries = { catId, catName -> pushUnique(CategoryEntriesRoute(catId.value, catName)) },
                )
            }

            entry<MilestonesRoute> {
                MilestonesScreen(
                    searchAndAnalyticsRepository = searchAndAnalyticsRepo,
                    chapterRepository = chapterRepo,
                    onBack = { backStack.removeLastOrNull() },
                    onOpenEntry = { entryId -> pushUnique(ReaderRoute(entryId = entryId.value)) },
                )
            }

            entry<BackupRestoreRoute> {
                EarlyBackupRestoreScreen(
                    manager = backupRestoreManager,
                    onBack = { backStack.removeLastOrNull() },
                )
            }

            entry<SettingsRoute> {
                SettingsScreen(
                    preferencesRepository = container.preferencesRepository,
                    journalRepository = journalRepo,
                    whisperModelManager = container.whisperModelManager,
                    onOpenBackupRestore = { pushUnique(BackupRestoreRoute) },
                    onBack = { backStack.removeLastOrNull() },
                )
            }
        },
    )

    if (pendingShare != null) {
        IncomingShareDialog(
            payload = pendingShare,
            journalRepository = journalRepo,
            attachmentRepository = attachmentRepo,
            clockProvider = container.clockProvider,
            onDismiss = onClearPendingShare,
            onOpenDraft = { draftId ->
                onClearPendingShare()
                pushUnique(EditorRoute(draftId = draftId.value))
            },
        )
    }
}
