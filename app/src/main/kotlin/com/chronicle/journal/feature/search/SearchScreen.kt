package com.chronicle.journal.feature.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.domain.model.Category
import com.chronicle.journal.domain.model.Chapter
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.JournalCollection
import com.chronicle.journal.domain.model.SearchFilterState
import com.chronicle.journal.domain.model.SearchResultItem
import com.chronicle.journal.domain.model.SearchResultKind
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.Tag
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.CollectionRepository
import com.chronicle.journal.domain.repository.OrganizationRepository
import com.chronicle.journal.domain.repository.SearchAndAnalyticsRepository
import java.time.LocalDate
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    searchAndAnalyticsRepository: SearchAndAnalyticsRepository,
    organizationRepository: OrganizationRepository,
    chapterRepository: ChapterRepository,
    collectionRepository: CollectionRepository,
    clockProvider: ClockProvider,
    initialFilter: SearchFilterState = SearchFilterState(),
    onBack: () -> Unit,
    onOpenEntry: (ChronicleId) -> Unit,
    onOpenLessons: () -> Unit,
    onOpenDecision: (ChronicleId) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var filters by remember { mutableStateOf(initialFilter) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<SearchResultItem>>(emptyList()) }

    val tagsWithCounts by organizationRepository.observeTagsWithCounts().collectAsState(initial = emptyList())
    val categoriesWithCounts by organizationRepository.observeCategoriesWithCounts().collectAsState(initial = emptyList())
    val chaptersWithCounts by chapterRepository.observeChaptersWithCounts().collectAsState(initial = emptyList())
    val collectionsWithCounts by collectionRepository.observeCollectionsWithCounts().collectAsState(initial = emptyList())
    val tags = remember(tagsWithCounts) { tagsWithCounts.map { it.tag } }
    val categories = remember(categoriesWithCounts) { categoriesWithCounts.map { it.category } }
    val chapters = remember(chaptersWithCounts) { chaptersWithCounts.map { it.chapter } }
    val collections = remember(collectionsWithCounts) { collectionsWithCounts.map { it.collection } }

    LaunchedEffect(query, filters) {
        if (query.isBlank() && filters.isEmpty) {
            results = emptyList()
            isSearching = false
            return@LaunchedEffect
        }
        isSearching = true
        if (query.isNotBlank()) {
            delay(250)
        }
        results = searchAndAnalyticsRepository.search(query = query, filters = filters, limit = 100, offset = 0)
        isSearching = false
    }

    val activeFilterCount = remember(filters) { countActiveFilters(filters) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Search") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showFilterSheet = true }) {
                        if (activeFilterCount > 0) {
                            BadgedBox(badge = { Badge { Text(activeFilterCount.toString()) } }) {
                                Icon(Icons.Default.FilterList, contentDescription = "Filters")
                            }
                        } else {
                            Icon(Icons.Default.FilterList, contentDescription = "Filters")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Search entries, tags, transcripts, lessons, decisions…") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
            )

            if (activeFilterCount > 0) {
                ActiveFilterChipsRow(
                    filters = filters,
                    chapters = chapters,
                    collections = collections,
                    categories = categories,
                    tags = tags,
                    onUpdateFilters = { filters = it },
                    onClearAll = { filters = SearchFilterState() },
                )
            }

            if (isSearching) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            } else if (query.isBlank() && filters.isEmpty) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Offline Full-Text Search",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Search across titles, Markdown bodies, English & Hindi text, tags, chapters, photo captions, transcripts, lessons, and decisions.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedButton(onClick = { showFilterSheet = true }) {
                            Text("Browse with Filters")
                        }
                    }
                }
            } else if (results.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "No matching records found.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    text = "${results.size} result${if (results.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(results, key = { "${it.kind.name}_${it.id.value}" }) { item ->
                        SearchResultCard(
                            item = item,
                            onClick = {
                                when (item.kind) {
                                    SearchResultKind.JOURNAL_ENTRY -> onOpenEntry(item.id)
                                    SearchResultKind.LESSON -> onOpenLessons()
                                    SearchResultKind.DECISION -> onOpenDecision(item.id)
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        SearchFilterBottomSheet(
            current = filters,
            today = clockProvider.todayLocalDate(),
            chapters = chapters,
            collections = collections,
            categories = categories,
            tags = tags,
            onApply = {
                filters = it
                showFilterSheet = false
            },
            onDismiss = { showFilterSheet = false },
        )
    }
}

@Composable
private fun ActiveFilterChipsRow(
    filters: SearchFilterState,
    chapters: List<Chapter>,
    collections: List<JournalCollection>,
    categories: List<Category>,
    tags: List<Tag>,
    onUpdateFilters: (SearchFilterState) -> Unit,
    onClearAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AssistChip(
            onClick = onClearAll,
            label = { Text("Clear all") },
        )
        if (filters.spaceFilter != SpaceFilter.ALL) {
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(spaceFilter = SpaceFilter.ALL)) },
                label = { Text(filters.spaceFilter.label) },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        filters.entryTypes.forEach { type ->
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(entryTypes = filters.entryTypes - type)) },
                label = { Text(type.displayName) },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        filters.chapterId?.let { chapId ->
            val name = chapters.firstOrNull { it.id == chapId }?.title ?: "Chapter"
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(chapterId = null, includeSubchapters = false)) },
                label = { Text(if (filters.includeSubchapters) "$name (+sub)" else name) },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        filters.collectionId?.let { colId ->
            val name = collections.firstOrNull { it.id == colId }?.title ?: "Collection"
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(collectionId = null)) },
                label = { Text(name) },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        filters.categoryId?.let { catId ->
            val name = categories.firstOrNull { it.id == catId }?.name ?: "Category"
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(categoryId = null)) },
                label = { Text(name) },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        filters.tagIds.forEach { tagId ->
            val name = tags.firstOrNull { it.id == tagId }?.name ?: "Tag"
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(tagIds = filters.tagIds - tagId)) },
                label = { Text("#$name") },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        if (filters.startDate != null || filters.endDate != null) {
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(startDate = null, endDate = null)) },
                label = { Text("${filters.startDate ?: "…"} to ${filters.endDate ?: "…"}") },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        if (filters.favoritesOnly) {
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(favoritesOnly = false)) },
                label = { Text("Favorites") },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        if (filters.bookmarkedOnly) {
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(bookmarkedOnly = false)) },
                label = { Text("Bookmarked") },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        if (filters.hasPhotosOnly) {
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(hasPhotosOnly = false)) },
                label = { Text("Has Photos") },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        if (filters.hasAudioOnly) {
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(hasAudioOnly = false)) },
                label = { Text("Has Audio") },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        if (filters.hasDocumentsOnly) {
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(hasDocumentsOnly = false)) },
                label = { Text("Has Documents") },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
        if (filters.includeArchived) {
            InputChip(
                selected = true,
                onClick = { onUpdateFilters(filters.copy(includeArchived = false)) },
                label = { Text("Include Archived") },
                trailingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
            )
        }
    }
}

@Composable
private fun SearchResultCard(
    item: SearchResultItem,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${item.kind.label} • ${if (item.spaceId == "professional") "Professional" else "Personal"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = item.occurredDate.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.snippet.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.snippet,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SearchFilterBottomSheet(
    current: SearchFilterState,
    today: LocalDate,
    chapters: List<Chapter>,
    collections: List<JournalCollection>,
    categories: List<Category>,
    tags: List<Tag>,
    onApply: (SearchFilterState) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(current) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Search Filters", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { draft = SearchFilterState() }) {
                    Text("Reset")
                }
            }

            Text("Journal Space", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SpaceFilter.entries.forEach { sf ->
                    FilterChip(
                        selected = draft.spaceFilter == sf,
                        onClick = { draft = draft.copy(spaceFilter = sf) },
                        label = { Text(sf.label) },
                    )
                }
            }

            Text("Entry Type", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EntryType.entries.forEach { type ->
                    val selected = type in draft.entryTypes
                    FilterChip(
                        selected = selected,
                        onClick = {
                            val next = if (selected) draft.entryTypes - type else draft.entryTypes + type
                            draft = draft.copy(entryTypes = next)
                        },
                        label = { Text(type.displayName) },
                    )
                }
            }

            Text("Date Range", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = draft.startDate == today.minusDays(7) && draft.endDate == today,
                    onClick = { draft = draft.copy(startDate = today.minusDays(7), endDate = today) },
                    label = { Text("Last 7 days") },
                )
                FilterChip(
                    selected = draft.startDate == today.minusDays(30) && draft.endDate == today,
                    onClick = { draft = draft.copy(startDate = today.minusDays(30), endDate = today) },
                    label = { Text("Last 30 days") },
                )
                FilterChip(
                    selected = draft.startDate == today.withDayOfMonth(1) && draft.endDate == today,
                    onClick = { draft = draft.copy(startDate = today.withDayOfMonth(1), endDate = today) },
                    label = { Text("This month") },
                )
                FilterChip(
                    selected = draft.startDate == today.withDayOfYear(1) && draft.endDate == today,
                    onClick = { draft = draft.copy(startDate = today.withDayOfYear(1), endDate = today) },
                    label = { Text("This year") },
                )
                if (draft.startDate != null || draft.endDate != null) {
                    FilterChip(
                        selected = false,
                        onClick = { draft = draft.copy(startDate = null, endDate = null) },
                        label = { Text("Clear dates") },
                    )
                }
            }

            if (chapters.isNotEmpty()) {
                Text("Chapter", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    chapters.forEach { ch ->
                        FilterChip(
                            selected = draft.chapterId == ch.id,
                            onClick = {
                                draft = draft.copy(
                                    chapterId = if (draft.chapterId == ch.id) null else ch.id,
                                )
                            },
                            label = { Text(ch.title) },
                        )
                    }
                }
                if (draft.chapterId != null) {
                    FilterToggleRow(
                        label = "Include subchapters",
                        checked = draft.includeSubchapters,
                        onCheckedChange = { draft = draft.copy(includeSubchapters = it) },
                    )
                }
            }

            if (collections.isNotEmpty()) {
                Text("Collection", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    collections.forEach { col ->
                        FilterChip(
                            selected = draft.collectionId == col.id,
                            onClick = {
                                draft = draft.copy(
                                    collectionId = if (draft.collectionId == col.id) null else col.id,
                                )
                            },
                            label = { Text(col.title) },
                        )
                    }
                }
            }

            if (categories.isNotEmpty()) {
                Text("Category", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = draft.categoryId == cat.id,
                            onClick = {
                                draft = draft.copy(
                                    categoryId = if (draft.categoryId == cat.id) null else cat.id,
                                )
                            },
                            label = { Text(cat.name) },
                        )
                    }
                }
            }

            if (tags.isNotEmpty()) {
                Text("Tags", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tags.forEach { tag ->
                        val selected = tag.id in draft.tagIds
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val next = if (selected) draft.tagIds - tag.id else draft.tagIds + tag.id
                                draft = draft.copy(tagIds = next)
                            },
                            label = { Text("#${tag.name}") },
                        )
                    }
                }
                if (draft.tagIds.size > 1) {
                    FilterToggleRow(
                        label = "Match all selected tags (AND)",
                        checked = draft.matchAllTags,
                        onCheckedChange = { draft = draft.copy(matchAllTags = it) },
                    )
                }
            }

            HorizontalDivider()
            FilterToggleRow("Favorites only", draft.favoritesOnly) { draft = draft.copy(favoritesOnly = it) }
            FilterToggleRow("Bookmarked only", draft.bookmarkedOnly) { draft = draft.copy(bookmarkedOnly = it) }
            FilterToggleRow("Has photos", draft.hasPhotosOnly) { draft = draft.copy(hasPhotosOnly = it) }
            FilterToggleRow("Has audio recordings", draft.hasAudioOnly) { draft = draft.copy(hasAudioOnly = it) }
            FilterToggleRow("Has documents", draft.hasDocumentsOnly) { draft = draft.copy(hasDocumentsOnly = it) }
            FilterToggleRow("Include archived entries", draft.includeArchived) { draft = draft.copy(includeArchived = it) }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(modifier = Modifier.width(8.dp))
                Button(onClick = { onApply(draft) }) { Text("Apply Filters") }
            }
        }
    }
}

@Composable
private fun FilterToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun countActiveFilters(f: SearchFilterState): Int {
    var c = 0
    if (f.spaceFilter != SpaceFilter.ALL) c++
    c += f.entryTypes.size
    if (f.chapterId != null) c++
    if (f.collectionId != null) c++
    if (f.categoryId != null) c++
    c += f.tagIds.size
    if (f.startDate != null || f.endDate != null) c++
    if (f.favoritesOnly) c++
    if (f.bookmarkedOnly) c++
    if (f.hasPhotosOnly) c++
    if (f.hasAudioOnly) c++
    if (f.hasDocumentsOnly) c++
    if (f.includeArchived) c++
    return c
}
