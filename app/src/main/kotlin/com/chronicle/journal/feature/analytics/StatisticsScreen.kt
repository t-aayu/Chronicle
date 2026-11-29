package com.chronicle.journal.feature.analytics

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.domain.model.CategoryAnalyticsItem
import com.chronicle.journal.domain.model.Chapter
import com.chronicle.journal.domain.model.ChapterStatistics
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.JournalStatistics
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.TagAnalyticsItem
import com.chronicle.journal.domain.model.WritingActivityDay
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.SearchAndAnalyticsRepository
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsScreen(
    searchAndAnalyticsRepository: SearchAndAnalyticsRepository,
    chapterRepository: ChapterRepository,
    clockProvider: ClockProvider,
    onBack: () -> Unit,
    onOpenChapter: (ChronicleId) -> Unit,
    onOpenTagEntries: (ChronicleId, String) -> Unit,
    onOpenCategoryEntries: (ChronicleId, String) -> Unit,
) {
    val today = remember { clockProvider.todayLocalDate() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var spaceFilter by remember { mutableStateOf(SpaceFilter.ALL) }
    var selectedYear by remember { mutableIntStateOf(today.year) }

    var stats by remember { mutableStateOf<JournalStatistics?>(null) }
    var activityDays by remember { mutableStateOf<List<WritingActivityDay>>(emptyList()) }
    var tagStats by remember { mutableStateOf<List<TagAnalyticsItem>>(emptyList()) }
    var categoryStats by remember { mutableStateOf<List<CategoryAnalyticsItem>>(emptyList()) }
    val chaptersWithCounts by chapterRepository.observeChaptersWithCounts().collectAsState(initial = emptyList())
    val chapters = remember(chaptersWithCounts) { chaptersWithCounts.map { it.chapter } }
    var selectedChapter by remember { mutableStateOf<Chapter?>(null) }
    var chapterStats by remember { mutableStateOf<ChapterStatistics?>(null) }

    LaunchedEffect(spaceFilter, today) {
        stats = searchAndAnalyticsRepository.getJournalStatistics(today, spaceFilter.spaceId)
        tagStats = searchAndAnalyticsRepository.getTagAnalytics(spaceFilter.spaceId)
        categoryStats = searchAndAnalyticsRepository.getCategoryAnalytics(spaceFilter.spaceId)
    }

    LaunchedEffect(selectedYear, spaceFilter) {
        activityDays = searchAndAnalyticsRepository.getWritingActivityForYear(selectedYear, spaceFilter.spaceId)
    }

    LaunchedEffect(selectedChapter) {
        chapterStats = selectedChapter?.let {
            searchAndAnalyticsRepository.getChapterStatistics(it.id, includeDescendants = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Statistics & Insights") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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

            TabRow(selectedTabIndex = selectedTab) {
                listOf("Overview", "Activity", "Chapters", "Tags").forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = { Text(title) },
                    )
                }
            }

            when (selectedTab) {
                0 -> OverviewStatsTab(stats = stats)
                1 -> WritingActivityTab(
                    year = selectedYear,
                    activityDays = activityDays,
                    stats = stats,
                    onPrevYear = { selectedYear-- },
                    onNextYear = { if (selectedYear < today.year) selectedYear++ },
                )
                2 -> ChaptersStatsTab(
                    chapters = chapters,
                    selectedChapter = selectedChapter,
                    chapterStats = chapterStats,
                    onSelectChapter = { selectedChapter = it },
                    onOpenChapter = onOpenChapter,
                )
                3 -> TagsAndCategoriesTab(
                    tagStats = tagStats,
                    categoryStats = categoryStats,
                    onOpenTagEntries = onOpenTagEntries,
                    onOpenCategoryEntries = onOpenCategoryEntries,
                )
            }
        }
    }
}

@Composable
private fun OverviewStatsTab(stats: JournalStatistics?) {
    if (stats == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SectionCard("Entries & Writing") {
                StatRow("Published entries", stats.totalPublishedEntries.toString())
                StatRow("Archived entries", stats.totalArchivedEntries.toString())
                StatRow("This month", stats.entriesThisMonth.toString())
                StatRow("This year", stats.entriesThisYear.toString())
                StatRow("Total words", stats.totalWords.toString())
                StatRow("Average words / entry", stats.averageWordsPerEntry.toString())
            }
        }
        item {
            SectionCard("Writing Consistency") {
                StatRow("Current streak", "${stats.currentStreakDays} day(s)")
                StatRow("Longest streak", "${stats.longestStreakDays} day(s)")
                StatRow("Total active writing days", stats.activeWritingDays.toString())
                StatRow("Active days this month", stats.activeDaysThisMonth.toString())
                StatRow("Active days this year", stats.activeDaysThisYear.toString())
            }
        }
        item {
            SectionCard("Spaces & Types") {
                StatRow("Personal space", stats.personalEntries.toString())
                StatRow("Professional space", stats.professionalEntries.toString())
                EntryType.entries.forEach { type ->
                    val count = stats.entryTypeCounts[type] ?: 0
                    if (count > 0) {
                        StatRow(type.displayName, count.toString())
                    }
                }
            }
        }
        item {
            SectionCard("Media & Reflections") {
                StatRow("Unique photographs", stats.photoCount.toString())
                StatRow("Unique voice recordings", stats.audioCount.toString())
                StatRow("Unique documents", stats.documentCount.toString())
                StatRow("Encrypted media size", formatBytes(stats.totalAttachmentBytes))
                StatRow("Reflections", stats.reflectionCount.toString())
                StatRow("Lessons captured", stats.lessonCount.toString())
                StatRow("Decisions logged", stats.decisionCount.toString())
                StatRow("Completed decision reviews", stats.completedReviewCount.toString())
            }
        }
    }
}

@Composable
private fun WritingActivityTab(
    year: Int,
    activityDays: List<WritingActivityDay>,
    stats: JournalStatistics?,
    onPrevYear: () -> Unit,
    onNextYear: () -> Unit,
) {
    val countByDate = remember(activityDays) { activityDays.associate { it.date to it.count } }
    val totalInYear = remember(activityDays) { activityDays.sumOf { it.count } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onPrevYear) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous year")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$year Writing Activity", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "${activityDays.size} active day(s) • $totalInYear published entry(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onNextYear) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next year")
                }
            }
        }
        item {
            YearlyHeatmapGrid(year = year, countByDate = countByDate)
        }
        item {
            Text(
                text = "Based on each entry's actual publication date. Backdated entries and backup restores do not inflate activity.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (stats != null) {
            item {
                SectionCard("Consistency Summary") {
                    StatRow("Current streak", "${stats.currentStreakDays} day(s)")
                    StatRow("Longest streak", "${stats.longestStreakDays} day(s)")
                    StatRow("Active days this year", stats.activeDaysThisYear.toString())
                }
            }
        }
    }
}

@Composable
private fun YearlyHeatmapGrid(
    year: Int,
    countByDate: Map<LocalDate, Int>,
) {
    val jan1 = LocalDate.of(year, 1, 1)
    val dec31 = LocalDate.of(year, 12, 31)
    val firstMonday = jan1.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    val weeks = remember(year) {
        val list = mutableListOf<List<LocalDate>>()
        var cursor = firstMonday
        while (!cursor.isAfter(dec31)) {
            val week = (0..6).map { cursor.plusDays(it.toLong()) }
            list.add(week)
            cursor = cursor.plusWeeks(1)
        }
        list
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            weeks.forEach { week ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    week.forEach { day ->
                        val inYear = day.year == year
                        val count = if (inYear) (countByDate[day] ?: 0) else 0
                        val color = when {
                            !inYear -> MaterialTheme.colorScheme.surface.copy(alpha = 0f)
                            count == 0 -> MaterialTheme.colorScheme.surfaceVariant
                            count == 1 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                            count == 2 -> MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Box(
                            modifier = Modifier
                                .size(11.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(color),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChaptersStatsTab(
    chapters: List<Chapter>,
    selectedChapter: Chapter?,
    chapterStats: ChapterStatistics?,
    onSelectChapter: (Chapter) -> Unit,
    onOpenChapter: (ChronicleId) -> Unit,
) {
    if (chapters.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No chapters created yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (selectedChapter != null && chapterStats != null) {
            item {
                SectionCard("Chapter: ${selectedChapter.title}") {
                    StatRow("Direct entries", chapterStats.directEntryCount.toString())
                    StatRow("Total (with subchapters)", chapterStats.totalWithDescendantsCount.toString())
                    StatRow(
                        "Date range",
                        if (chapterStats.earliestEntryDate != null) {
                            "${chapterStats.earliestEntryDate} – ${chapterStats.latestEntryDate}"
                        } else {
                            "No entries yet"
                        },
                    )
                    StatRow("Total words", chapterStats.totalWords.toString())
                    StatRow("Photos / Audio / Docs", "${chapterStats.photoCount} / ${chapterStats.audioCount} / ${chapterStats.documentCount}")
                    StatRow("Associated lessons", chapterStats.associatedLessonCount.toString())
                    TextButton(onClick = { onOpenChapter(selectedChapter.id) }) {
                        Text("Open Chapter")
                    }
                }
            }
        }
        items(chapters, key = { it.id.value }) { chapter ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectChapter(chapter) },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(chapter.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${chapter.startDate} – ${chapter.endDate?.toString() ?: "Ongoing"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = if (selectedChapter?.id == chapter.id) "Selected" else "Inspect",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun TagsAndCategoriesTab(
    tagStats: List<TagAnalyticsItem>,
    categoryStats: List<CategoryAnalyticsItem>,
    onOpenTagEntries: (ChronicleId, String) -> Unit,
    onOpenCategoryEntries: (ChronicleId, String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text("Most-Used Tags", style = MaterialTheme.typography.titleMedium)
        }
        if (tagStats.isEmpty()) {
            item {
                Text("No tagged entries yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(tagStats, key = { it.tag.id.value }) { item ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenTagEntries(item.tag.id, item.tag.name) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("#${item.tag.name}", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text("${item.count} entries", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(8.dp))
            Text("Categories", style = MaterialTheme.typography.titleMedium)
        }
        items(categoryStats, key = { it.category.id.value }) { item ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = item.category.id.value != "uncategorized") {
                        onOpenCategoryEntries(item.category.id, item.category.name)
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(item.category.name, style = MaterialTheme.typography.bodyLarge)
                    Text("${item.count} entries", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "%.1f KB".format(kb)
    val mb = kb / 1024.0
    return "%.1f MB".format(mb)
}
