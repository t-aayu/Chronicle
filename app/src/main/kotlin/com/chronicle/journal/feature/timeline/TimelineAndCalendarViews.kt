package com.chronicle.journal.feature.timeline

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.domain.model.Chapter
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.TimelineSortOrder
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.SearchAndAnalyticsRepository
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun TimelineAndCalendarView(
    searchAndAnalyticsRepository: SearchAndAnalyticsRepository,
    clockProvider: ClockProvider,
    spaceFilter: SpaceFilter,
    onOpenEntry: (ChronicleId) -> Unit,
    onNewEntryForDate: (LocalDate) -> Unit,
    onOpenMilestones: () -> Unit,
) {
    var calendarMode by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(
                selected = !calendarMode,
                onClick = { calendarMode = false },
                label = { Text("Timeline") },
            )
            FilterChip(
                selected = calendarMode,
                onClick = { calendarMode = true },
                leadingIcon = { Icon(Icons.Default.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp)) },
                label = { Text("Calendar") },
            )
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenMilestones) {
                Icon(Icons.Default.Flag, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(" Milestones", style = MaterialTheme.typography.labelLarge)
            }
        }

        if (calendarMode) {
            CalendarBrowseContent(
                searchAndAnalyticsRepository = searchAndAnalyticsRepository,
                clockProvider = clockProvider,
                spaceFilter = spaceFilter,
                onOpenEntry = onOpenEntry,
                onNewEntryForDate = onNewEntryForDate,
            )
        } else {
            ChronologicalTimelineContent(
                searchAndAnalyticsRepository = searchAndAnalyticsRepository,
                spaceFilter = spaceFilter,
                onOpenEntry = onOpenEntry,
            )
        }
    }
}

@Composable
private fun ChronologicalTimelineContent(
    searchAndAnalyticsRepository: SearchAndAnalyticsRepository,
    spaceFilter: SpaceFilter,
    onOpenEntry: (ChronicleId) -> Unit,
) {
    val pageSize = 30
    var sortOrder by remember { mutableStateOf(TimelineSortOrder.NEWEST_FIRST) }
    var entries by remember { mutableStateOf<List<JournalEntry>>(emptyList()) }
    var hasMore by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(spaceFilter, sortOrder) {
        isLoading = true
        val page = searchAndAnalyticsRepository.getTimelinePage(
            spaceId = spaceFilter.spaceId,
            sortOrder = sortOrder,
            limit = pageSize,
            offset = 0,
        )
        entries = page
        hasMore = page.size >= pageSize
        isLoading = false
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = {
                    sortOrder = if (sortOrder == TimelineSortOrder.NEWEST_FIRST) {
                        TimelineSortOrder.OLDEST_FIRST
                    } else {
                        TimelineSortOrder.NEWEST_FIRST
                    }
                },
            ) {
                Icon(Icons.Default.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(if (sortOrder == TimelineSortOrder.NEWEST_FIRST) " Newest first" else " Oldest first")
            }
            if (sortOrder != TimelineSortOrder.NEWEST_FIRST) {
                TextButton(onClick = { sortOrder = TimelineSortOrder.NEWEST_FIRST }) {
                    Text("Back to Latest")
                }
            }
        }

        if (isLoading && entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "No published entries in this space yet.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            val grouped = remember(entries) { entries.groupBy { it.occurredDate } }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                grouped.forEach { (date, dayEntries) ->
                    item(key = "hdr_$date") {
                        Text(
                            text = "${date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())}, $date",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                        )
                    }
                    items(dayEntries, key = { it.id.value }) { entry ->
                        TimelineEntryCard(entry = entry, onClick = { onOpenEntry(entry.id) })
                    }
                }
                if (hasMore) {
                    item(key = "load_more") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val nextPage = searchAndAnalyticsRepository.getTimelinePage(
                                            spaceId = spaceFilter.spaceId,
                                            sortOrder = sortOrder,
                                            limit = pageSize,
                                            offset = entries.size,
                                        )
                                        entries = (entries + nextPage).distinctBy { it.id }
                                        hasMore = nextPage.size >= pageSize
                                    }
                                },
                            ) {
                                Text("Load more entries")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarBrowseContent(
    searchAndAnalyticsRepository: SearchAndAnalyticsRepository,
    clockProvider: ClockProvider,
    spaceFilter: SpaceFilter,
    onOpenEntry: (ChronicleId) -> Unit,
    onNewEntryForDate: (LocalDate) -> Unit,
) {
    val today = remember { clockProvider.todayLocalDate() }
    var currentMonth by remember { mutableStateOf(YearMonth.from(today)) }
    var selectedDate by remember { mutableStateOf(today) }
    var countsByDate by remember { mutableStateOf<Map<LocalDate, Int>>(emptyMap()) }
    var selectedEntries by remember { mutableStateOf<List<JournalEntry>>(emptyList()) }

    LaunchedEffect(currentMonth, spaceFilter) {
        countsByDate = searchAndAnalyticsRepository
            .getMonthlyCalendarCounts(currentMonth, spaceFilter.spaceId)
            .associate { it.date to it.count }
    }

    LaunchedEffect(selectedDate, spaceFilter) {
        selectedEntries = searchAndAnalyticsRepository.getEntriesForDate(selectedDate, spaceFilter.spaceId)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { currentMonth = currentMonth.minusMonths(1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
                }
                Text(
                    text = "${currentMonth.month.getDisplayName(TextStyle.FULL, Locale.getDefault())} ${currentMonth.year}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Row {
                    TextButton(onClick = {
                        currentMonth = YearMonth.from(today)
                        selectedDate = today
                    }) {
                        Text("Today")
                    }
                    IconButton(onClick = { currentMonth = currentMonth.plusMonths(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
                    }
                }
            }
        }

        item {
            MonthlyCalendarGrid(
                yearMonth = currentMonth,
                selectedDate = selectedDate,
                today = today,
                countsByDate = countsByDate,
                onSelectDate = { selectedDate = it },
            )
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Entries on $selectedDate",
                    style = MaterialTheme.typography.titleSmall,
                )
                Button(onClick = { onNewEntryForDate(selectedDate) }) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(" New Entry")
                }
            }
        }

        if (selectedEntries.isEmpty()) {
            item {
                Text(
                    text = "No published entries on this date.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            items(selectedEntries, key = { it.id.value }) { entry ->
                TimelineEntryCard(entry = entry, onClick = { onOpenEntry(entry.id) })
            }
        }
    }
}

@Composable
private fun MonthlyCalendarGrid(
    yearMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    countsByDate: Map<LocalDate, Int>,
    onSelectDate: (LocalDate) -> Unit,
) {
    val daysHeader = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
    val firstDay = yearMonth.atDay(1)
    val leadingBlanks = (firstDay.dayOfWeek.value - 1).coerceAtLeast(0)
    val totalDays = yearMonth.lengthOfMonth()
    val cells = buildList<LocalDate?> {
        repeat(leadingBlanks) { add(null) }
        for (d in 1..totalDays) add(yearMonth.atDay(d))
        while (size % 7 != 0) add(null)
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            daysHeader.forEach { label ->
                Text(
                    text = label,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        cells.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    if (day == null) {
                        Spacer(modifier = Modifier.weight(1f).height(44.dp))
                    } else {
                        val isSelected = day == selectedDate
                        val isToday = day == today
                        val count = countsByDate[day] ?: 0
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isSelected -> MaterialTheme.colorScheme.primary
                                        isToday -> MaterialTheme.colorScheme.primaryContainer
                                        else -> MaterialTheme.colorScheme.surface
                                    },
                                )
                                .clickable { onSelectDate(day) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = day.dayOfMonth.toString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            )
                            if (count > 0) {
                                Text(
                                    text = "•$count",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MilestonesScreen(
    searchAndAnalyticsRepository: SearchAndAnalyticsRepository,
    chapterRepository: ChapterRepository,
    onBack: () -> Unit,
    onOpenEntry: (ChronicleId) -> Unit,
) {
    var spaceFilter by remember { mutableStateOf(SpaceFilter.ALL) }
    var selectedChapterId by remember { mutableStateOf<ChronicleId?>(null) }
    var sortOrder by remember { mutableStateOf(TimelineSortOrder.NEWEST_FIRST) }
    var entries by remember { mutableStateOf<List<JournalEntry>>(emptyList()) }
    val chaptersWithCounts by chapterRepository.observeChaptersWithCounts().collectAsState(initial = emptyList())
    val chapters = remember(chaptersWithCounts) { chaptersWithCounts.map { it.chapter } }

    LaunchedEffect(spaceFilter, selectedChapterId, sortOrder) {
        entries = searchAndAnalyticsRepository.getTimelinePage(
            spaceId = spaceFilter.spaceId,
            sortOrder = sortOrder,
            limit = 200,
            offset = 0,
            entryType = EntryType.MILESTONE,
            chapterId = selectedChapterId,
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Milestones") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            sortOrder = if (sortOrder == TimelineSortOrder.NEWEST_FIRST) {
                                TimelineSortOrder.OLDEST_FIRST
                            } else {
                                TimelineSortOrder.NEWEST_FIRST
                            }
                        },
                    ) {
                        Icon(Icons.Default.SwapVert, contentDescription = "Sort order")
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SpaceFilter.entries.forEach { sf ->
                    FilterChip(
                        selected = spaceFilter == sf,
                        onClick = { spaceFilter = sf },
                        label = { Text(sf.label) },
                    )
                }
            }
            if (chapters.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedChapterId == null,
                        onClick = { selectedChapterId = null },
                        label = { Text("All Chapters") },
                    )
                    chapters.take(4).forEach { chapter ->
                        FilterChip(
                            selected = selectedChapterId == chapter.id,
                            onClick = {
                                selectedChapterId = if (selectedChapterId == chapter.id) null else chapter.id
                            },
                            label = { Text(chapter.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }

            if (entries.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No milestone entries recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                val byYear = remember(entries) { entries.groupBy { it.occurredDate.year } }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    byYear.forEach { (year, yearEntries) ->
                        item(key = "yr_$year") {
                            Text(
                                text = year.toString(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        items(yearEntries, key = { it.id.value }) { entry ->
                            TimelineEntryCard(entry = entry, onClick = { onOpenEntry(entry.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineEntryCard(
    entry: JournalEntry,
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
            ) {
                Text(
                    text = "${entry.entryType.displayName} • ${if (entry.spaceId == "professional") "Professional" else "Personal"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                entry.occurredTime?.let {
                    Text(
                        text = it.toString().take(5),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = entry.title?.ifBlank { "Untitled Entry" } ?: "Untitled Entry",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val preview = entry.markdownBody.replace('\n', ' ').trim()
            if (preview.isNotEmpty()) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
