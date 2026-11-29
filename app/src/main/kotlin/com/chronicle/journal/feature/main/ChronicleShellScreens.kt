package com.chronicle.journal.feature.main

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.Create
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chronicle.journal.R
import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.FutureLetterStatus
import com.chronicle.journal.domain.model.JournalDraft
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.model.JournalTemplate
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.DecisionRepository
import com.chronicle.journal.domain.repository.FutureLetterRepository
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.ReflectionRepository
import com.chronicle.journal.domain.repository.TemplateRepository
import com.chronicle.journal.feature.chapters.ChaptersTab
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

enum class PrimaryTab(
    val label: String,
    val icon: ImageVector,
) {
    TODAY("Today", Icons.Outlined.Today),
    TIMELINE("Timeline", Icons.Outlined.History),
    CREATE("Create", Icons.Outlined.Create),
    CHAPTERS("Chapters", Icons.Outlined.Book),
    LIBRARY("Library", Icons.Outlined.AutoStories),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChronicleHomeShell(
    journalRepository: JournalRepository,
    templateRepository: TemplateRepository,
    preferencesRepository: PreferencesRepository,
    chapterRepository: ChapterRepository,
    clockProvider: ClockProvider,
    reflectionRepository: ReflectionRepository? = null,
    decisionRepository: DecisionRepository? = null,
    futureLetterRepository: FutureLetterRepository? = null,
    searchAndAnalyticsRepository: com.chronicle.journal.domain.repository.SearchAndAnalyticsRepository? = null,
    onNewBlankEntry: (EntryType?) -> Unit,
    onNewEntryForDate: (java.time.LocalDate) -> Unit = { onNewBlankEntry(null) },
    onNewFromTemplate: (ChronicleId) -> Unit,
    onResumeDraft: (ChronicleId) -> Unit,
    onOpenEntry: (ChronicleId) -> Unit,
    onOpenChapter: (ChronicleId) -> Unit,
    onOpenTemplates: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenTags: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenCollections: () -> Unit,
    onOpenReflections: () -> Unit = {},
    onOpenLessons: () -> Unit = {},
    onOpenDecisions: () -> Unit = {},
    onOpenFutureLetters: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenStatistics: () -> Unit = {},
    onOpenMilestones: () -> Unit = {},
    onOpenArchive: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val prefs by preferencesRepository.preferences
        .collectAsStateWithLifecycle(initialValue = AppPreferences())
    val spaceFilter = prefs.selectedSpaceFilter
    val scope = rememberCoroutineScope()
    val today = clockProvider.todayLocalDate()
    val recentEntries by journalRepository.observeRecentPublished(limit = 20, spaceId = spaceFilter.spaceId)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val allEntries by journalRepository.observeAllPublished(spaceId = spaceFilter.spaceId)
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val drafts by journalRepository.observeDrafts()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val templates by templateRepository.observeTemplates()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val todayEntryCount by (reflectionRepository?.observeEntryCountOnDate(today)
        ?: kotlinx.coroutines.flow.flowOf(0))
        .collectAsStateWithLifecycle(initialValue = 0)
    val scheduledReviews by (decisionRepository?.observeScheduledReviews()
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val letters by (futureLetterRepository?.observeLetters(null)
        ?: kotlinx.coroutines.flow.flowOf(emptyList()))
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val dueReviewsCount = scheduledReviews.count { !it.scheduledDate.isAfter(today) }
    val availableLettersCount = letters.count {
        it.status == FutureLetterStatus.AVAILABLE ||
            (it.status == FutureLetterStatus.SEALED && !today.isBefore(it.revealDate))
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                actions = {
                    IconButton(onClick = onOpenSearch) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.primary,
                ),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceVariant) {
                PrimaryTab.entries.forEachIndexed { index, tab ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(tab.icon, contentDescription = tab.label) },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (PrimaryTab.entries[selectedTab]) {
                PrimaryTab.TODAY -> TodayTab(
                    clockProvider = clockProvider,
                    spaceFilter = spaceFilter,
                    onSelectSpaceFilter = { next ->
                        scope.launch { preferencesRepository.setSelectedSpaceFilter(next) }
                    },
                    drafts = drafts,
                    recentEntries = recentEntries,
                    todayEntryCount = todayEntryCount,
                    dueReviewsCount = dueReviewsCount,
                    availableLettersCount = availableLettersCount,
                    memoriesEnabled = prefs.memoriesEnabled,
                    searchAndAnalyticsRepository = searchAndAnalyticsRepository,
                    journalRepository = journalRepository,
                    onNewBlankEntry = { onNewBlankEntry(null) },
                    onOpenReflections = onOpenReflections,
                    onOpenDecisions = onOpenDecisions,
                    onOpenFutureLetters = onOpenFutureLetters,
                    onOpenStatistics = onOpenStatistics,
                    onResumeDraft = onResumeDraft,
                    onOpenEntry = onOpenEntry,
                )
                PrimaryTab.TIMELINE -> if (searchAndAnalyticsRepository != null) {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.padding(horizontal = ChronicleSpacing.md, vertical = ChronicleSpacing.xs)) {
                            SpaceFilterStrip(
                                selected = spaceFilter,
                                onSelect = { next ->
                                    scope.launch { preferencesRepository.setSelectedSpaceFilter(next) }
                                },
                            )
                        }
                        com.chronicle.journal.feature.timeline.TimelineAndCalendarView(
                            searchAndAnalyticsRepository = searchAndAnalyticsRepository,
                            clockProvider = clockProvider,
                            spaceFilter = spaceFilter,
                            onOpenEntry = onOpenEntry,
                            onNewEntryForDate = onNewEntryForDate,
                            onOpenMilestones = onOpenMilestones,
                        )
                    }
                } else {
                    TimelineTab(
                        spaceFilter = spaceFilter,
                        onSelectSpaceFilter = { next ->
                            scope.launch { preferencesRepository.setSelectedSpaceFilter(next) }
                        },
                        entries = allEntries,
                        onOpenEntry = onOpenEntry,
                    )
                }
                PrimaryTab.CREATE -> CreateTab(
                    drafts = drafts,
                    templates = templates,
                    onNewBlankEntry = onNewBlankEntry,
                    onNewFromTemplate = onNewFromTemplate,
                    onResumeDraft = onResumeDraft,
                    onOpenTemplates = onOpenTemplates,
                )
                PrimaryTab.CHAPTERS -> ChaptersTab(
                    chapterRepository = chapterRepository,
                    clockProvider = clockProvider,
                    onOpenChapter = onOpenChapter,
                )
                PrimaryTab.LIBRARY -> LibraryTab(
                    onOpenStatistics = onOpenStatistics,
                    onOpenMilestones = onOpenMilestones,
                    onOpenFavorites = onOpenFavorites,
                    onOpenBookmarks = onOpenBookmarks,
                    onOpenTags = onOpenTags,
                    onOpenCategories = onOpenCategories,
                    onOpenCollections = onOpenCollections,
                    onOpenReflections = onOpenReflections,
                    onOpenLessons = onOpenLessons,
                    onOpenDecisions = onOpenDecisions,
                    onOpenFutureLetters = onOpenFutureLetters,
                    onOpenArchive = onOpenArchive,
                    onOpenTrash = onOpenTrash,
                    onOpenTemplates = onOpenTemplates,
                )
            }
        }
    }
}

@Composable
private fun SpaceFilterStrip(
    selected: SpaceFilter,
    onSelect: (SpaceFilter) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
        Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
            SpaceFilter.entries.forEach { option ->
                FilterChip(
                    selected = selected == option,
                    onClick = { onSelect(option) },
                    label = { Text(option.label) },
                )
            }
        }
        if (selected == SpaceFilter.PROFESSIONAL) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Professional space reminder: Keep reflections personal and general. Do not store confidential government or official records here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(ChronicleSpacing.sm),
                )
            }
        }
    }
}

@Composable
private fun TodayTab(
    clockProvider: ClockProvider,
    spaceFilter: SpaceFilter,
    onSelectSpaceFilter: (SpaceFilter) -> Unit,
    drafts: List<JournalDraft>,
    recentEntries: List<JournalEntry>,
    todayEntryCount: Int,
    dueReviewsCount: Int,
    availableLettersCount: Int,
    memoriesEnabled: Boolean,
    searchAndAnalyticsRepository: com.chronicle.journal.domain.repository.SearchAndAnalyticsRepository?,
    journalRepository: JournalRepository,
    onNewBlankEntry: () -> Unit,
    onOpenReflections: () -> Unit,
    onOpenDecisions: () -> Unit,
    onOpenFutureLetters: () -> Unit,
    onOpenStatistics: () -> Unit,
    onResumeDraft: (ChronicleId) -> Unit,
    onOpenEntry: (ChronicleId) -> Unit,
) {
    val today = clockProvider.todayLocalDate()
    val todayFormatted = today.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL))
    val scope = rememberCoroutineScope()
    var onThisDayMemories by remember { mutableStateOf<List<com.chronicle.journal.domain.model.OnThisDayMemory>>(emptyList()) }
    var rediscoveredMemory by remember { mutableStateOf<JournalEntry?>(null) }
    var recentMemoryIds by remember { mutableStateOf<Set<ChronicleId>>(emptySet()) }
    var statsSummary by remember { mutableStateOf<com.chronicle.journal.domain.model.JournalStatistics?>(null) }

    LaunchedEffect(memoriesEnabled, today, recentEntries.size) {
        if (memoriesEnabled && searchAndAnalyticsRepository != null) {
            onThisDayMemories = searchAndAnalyticsRepository.getOnThisDayMemories(today)
        } else {
            onThisDayMemories = emptyList()
            rediscoveredMemory = null
        }
    }

    LaunchedEffect(spaceFilter, today, recentEntries.size) {
        statsSummary = searchAndAnalyticsRepository?.getJournalStatistics(today, spaceFilter.spaceId)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(ChronicleSpacing.md),
        verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.md),
    ) {
        item {
            Text(
                text = todayFormatted,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Today",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
        }

        item { SpaceFilterStrip(selected = spaceFilter, onSelect = onSelectSpaceFilter) }

        if (statsSummary != null && (statsSummary!!.activeDaysThisMonth > 0 || statsSummary!!.currentStreakDays > 0)) {
            item {
                val s = statsSummary!!
                Card(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenStatistics),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(ChronicleSpacing.sm),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Writing: ${s.activeDaysThisMonth} active day(s) this month · ${s.currentStreakDays}d streak",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = "Insights",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        if (memoriesEnabled && onThisDayMemories.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    Text("On This Day", style = MaterialTheme.typography.titleMedium)
                    onThisDayMemories.take(3).forEach { memory ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenEntry(memory.entry.id) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)),
                        ) {
                            Column(Modifier.padding(ChronicleSpacing.sm)) {
                                Text(
                                    text = "${memory.yearsAgo} year${if (memory.yearsAgo == 1) "" else "s"} ago • ${memory.entry.occurredDate}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = memory.entry.title?.ifBlank { "Untitled Entry" } ?: "Untitled Entry",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                            }
                        }
                    }
                }
            }
        }

        if (memoriesEnabled && searchAndAnalyticsRepository != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val next = searchAndAnalyticsRepository.getRandomEligibleMemory(today, recentMemoryIds)
                                if (next != null) {
                                    rediscoveredMemory = next
                                    recentMemoryIds = (recentMemoryIds + next.id).take(15).toSet()
                                }
                            }
                        },
                    ) {
                        Text(if (rediscoveredMemory == null) "Rediscover a memory" else "Another memory")
                    }
                    rediscoveredMemory?.let { mem ->
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { onOpenEntry(mem.id) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
                        ) {
                            Column(Modifier.padding(ChronicleSpacing.sm), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                                Text(
                                    text = "Memory from ${mem.occurredDate}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(mem.title?.ifBlank { "Untitled Entry" } ?: "Untitled Entry", style = MaterialTheme.typography.titleSmall)
                                Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                                    TextButton(onClick = {
                                        scope.launch {
                                            val next = !mem.isFavorite
                                            journalRepository.setFavorite(mem.id, next)
                                            rediscoveredMemory = mem.copy(isFavorite = next)
                                        }
                                    }) { Text(if (mem.isFavorite) "Favourited" else "Favourite") }
                                    TextButton(onClick = {
                                        scope.launch {
                                            val next = !mem.isBookmarked
                                            journalRepository.setBookmark(mem.id, next)
                                            rediscoveredMemory = mem.copy(isBookmarked = next)
                                        }
                                    }) { Text(if (mem.isBookmarked) "Bookmarked" else "Bookmark") }
                                    TextButton(onClick = {
                                        scope.launch {
                                            searchAndAnalyticsRepository.setExcludeFromMemories(mem.id, true)
                                            rediscoveredMemory = null
                                        }
                                    }) { Text("Exclude") }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                Button(onClick = onNewBlankEntry, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Outlined.Add, contentDescription = null)
                    Spacer(Modifier.width(ChronicleSpacing.xs))
                    Text("New Entry")
                }
                OutlinedButton(onClick = onOpenReflections) {
                    Text(if (todayEntryCount > 0) "Reflect ($todayEntryCount)" else "Daily Reflection")
                }
            }
        }

        if (dueReviewsCount > 0 || availableLettersCount > 0) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                    if (dueReviewsCount > 0) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenDecisions),
                        ) {
                            Text(
                                text = "$dueReviewsCount decision review(s) due or overdue",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(ChronicleSpacing.sm),
                            )
                        }
                    }
                    if (availableLettersCount > 0) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                            modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenFutureLetters),
                        ) {
                            Text(
                                text = "$availableLettersCount letter(s) from your past ready to open",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(ChronicleSpacing.sm),
                            )
                        }
                    }
                }
            }
        }

        if (drafts.isNotEmpty()) {
            item { Text("Unfinished Drafts", style = MaterialTheme.typography.titleMedium) }
            items(drafts, key = { it.id.value }) { draft ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth().clickable { onResumeDraft(draft.id) },
                ) {
                    Column(Modifier.padding(ChronicleSpacing.md)) {
                        Text(draft.displayTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Resume draft · ${draft.entryType.displayName}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }
        }

        item { Text("Recent Entries", style = MaterialTheme.typography.titleMedium) }

        if (recentEntries.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(ChronicleSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
                    ) {
                        Text("Your Chronicle begins here", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "No entries yet. Capture a reflection, lesson, or experience when you are ready.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            items(recentEntries, key = { it.id.value }) { entry ->
                EntrySummaryCard(entry = entry, onClick = { onOpenEntry(entry.id) })
            }
        }
    }
}

@Composable
private fun TimelineTab(
    spaceFilter: SpaceFilter,
    onSelectSpaceFilter: (SpaceFilter) -> Unit,
    entries: List<JournalEntry>,
    onOpenEntry: (ChronicleId) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(ChronicleSpacing.md),
        verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
    ) {
        item {
            Text("Timeline", style = MaterialTheme.typography.headlineMedium)
            Text(
                text = "Active entries.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        item { SpaceFilterStrip(selected = spaceFilter, onSelect = onSelectSpaceFilter) }
        if (entries.isEmpty()) {
            item {
                Text(
                    text = "No published entries yet.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(entries, key = { it.id.value }) { entry ->
                EntrySummaryCard(entry = entry, onClick = { onOpenEntry(entry.id) })
            }
        }
    }
}

@Composable
private fun CreateTab(
    drafts: List<JournalDraft>,
    templates: List<JournalTemplate>,
    onNewBlankEntry: (EntryType?) -> Unit,
    onNewFromTemplate: (ChronicleId) -> Unit,
    onResumeDraft: (ChronicleId) -> Unit,
    onOpenTemplates: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(ChronicleSpacing.md),
        verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
    ) {
        item {
            Text("Create", style = MaterialTheme.typography.headlineMedium)
            Button(onClick = { onNewBlankEntry(null) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.Create, contentDescription = null)
                Spacer(Modifier.width(ChronicleSpacing.xs))
                Text("Blank Journal Entry")
            }
        }

        if (drafts.isNotEmpty()) {
            item { Text("Continue Draft", style = MaterialTheme.typography.titleMedium) }
            items(drafts, key = { "create_draft_${it.id.value}" }) { draft ->
                OutlinedButton(onClick = { onResumeDraft(draft.id) }, modifier = Modifier.fillMaxWidth()) {
                    Text("${draft.displayTitle} (${draft.entryType.displayName})")
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Custom Templates", style = MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick = onOpenTemplates) { Text("Manage") }
            }
        }
        if (templates.isEmpty()) {
            item {
                Text(
                    text = "No custom templates yet. Create one under Library or Manage.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(templates, key = { it.id.value }) { template ->
                OutlinedButton(onClick = { onNewFromTemplate(template.id) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.Description, contentDescription = null)
                    Spacer(Modifier.width(ChronicleSpacing.xs))
                    Text("${template.name} · ${template.defaultEntryType.displayName}")
                }
            }
        }

        item { Text("Start by Entry Type", style = MaterialTheme.typography.titleMedium) }
        items(EntryType.entries, key = { it.stableId }) { type ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth().clickable { onNewBlankEntry(type) },
            ) {
                Column(Modifier.padding(ChronicleSpacing.sm)) {
                    Text(type.displayName, style = MaterialTheme.typography.titleMedium)
                    type.phase1ANote?.let { note ->
                        Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTab(
    onOpenStatistics: () -> Unit,
    onOpenMilestones: () -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenTags: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenCollections: () -> Unit,
    onOpenReflections: () -> Unit,
    onOpenLessons: () -> Unit,
    onOpenDecisions: () -> Unit,
    onOpenFutureLetters: () -> Unit,
    onOpenArchive: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenTemplates: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(ChronicleSpacing.md),
        verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
    ) {
        Text("Library", style = MaterialTheme.typography.headlineMedium)

        LibrarySectionCard("Statistics & Insights", "Writing activity heatmap, streaks, chapter & tag analytics.", onOpenStatistics)
        LibrarySectionCard("Milestones", "Chronological timeline of your recorded milestones.", onOpenMilestones)
        LibrarySectionCard("Reflections", "Daily, weekly, monthly, annual & professional reflection templates.", onOpenReflections)
        LibrarySectionCard("Lessons Library", "Reusable life & professional insights extracted from your journal.", onOpenLessons)
        LibrarySectionCard("Decision Journal", "Record decisions, preserve original reasoning, and schedule reviews.", onOpenDecisions)
        LibrarySectionCard("Letters to Future Self", "Write sealed letters with future reveal dates.", onOpenFutureLetters)
        LibrarySectionCard("Favourites", "Meaningful entries marked as favourites.", onOpenFavorites)
        LibrarySectionCard("Bookmarks", "Entries saved to revisit later.", onOpenBookmarks)
        LibrarySectionCard("Tags", "Browse, rename, and manage entry tags.", onOpenTags)
        LibrarySectionCard("Categories", "Organise entries by optional category.", onOpenCategories)
        LibrarySectionCard("Collections", "Group entries into flat thematic collections.", onOpenCollections)
        LibrarySectionCard("Custom Templates", "Create, edit, preview, and manage reusable templates.", onOpenTemplates)
        LibrarySectionCard("Archive", "Archived entries preserved indefinitely.", onOpenArchive)
        LibrarySectionCard("Trash", "Recoverable deleted entries and permanent purge.", onOpenTrash)

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(ChronicleSpacing.md), verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
                Text("Upcoming Library Sections", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "Yearbooks & Memoirs (Phase 5) are not yet available.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LibrarySectionCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(Modifier.padding(ChronicleSpacing.md)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun EntrySummaryCard(
    entry: JournalEntry,
    onClick: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(ChronicleSpacing.md),
            verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${entry.occurredDate.format(DateTimeFormatter.ISO_LOCAL_DATE)} · ${entry.entryType.displayName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xxs)) {
                    if (entry.isFavorite) {
                        Icon(
                            Icons.Filled.Favorite,
                            contentDescription = "Favourite",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    if (entry.isBookmarked) {
                        Icon(
                            Icons.Filled.Bookmark,
                            contentDescription = "Bookmarked",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Text(entry.displayTitle, style = MaterialTheme.typography.titleLarge)
            val preview = entry.markdownBody.lineSequence().firstOrNull { it.isNotBlank() }?.take(120)
            if (!preview.isNullOrBlank()) {
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun DatabaseFailureScreen(error: ChronicleError) {
    Box(
        modifier = Modifier.fillMaxSize().padding(ChronicleSpacing.lg),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(ChronicleSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
            ) {
                Text(
                    text = "Encrypted Storage Unavailable",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = error.userMessage,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = "Chronicle has preserved your existing database and will not replace it with an unencrypted or empty store.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }
    }
}
