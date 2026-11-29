package com.chronicle.journal.data.repository

import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.database.CategoryDao
import com.chronicle.journal.core.database.ChapterDao
import com.chronicle.journal.core.database.ChronicleDatabase
import com.chronicle.journal.core.database.ChronicleSearchFtsEntity
import com.chronicle.journal.core.database.DecisionDao
import com.chronicle.journal.core.database.JournalEntryDao
import com.chronicle.journal.core.database.LessonDao
import com.chronicle.journal.core.database.SearchAndAnalyticsDao
import com.chronicle.journal.domain.model.AttachmentKind
import com.chronicle.journal.domain.model.CalendarDayCount
import com.chronicle.journal.domain.model.Category
import com.chronicle.journal.domain.model.CategoryAnalyticsItem
import com.chronicle.journal.domain.model.ChapterStatistics
import com.chronicle.journal.domain.model.EntryStatus
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.model.JournalStatistics
import com.chronicle.journal.domain.model.OnThisDayMemory
import com.chronicle.journal.domain.model.SearchFilterState
import com.chronicle.journal.domain.model.SearchResultItem
import com.chronicle.journal.domain.model.SearchResultKind
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.Tag
import com.chronicle.journal.domain.model.TagAnalyticsItem
import com.chronicle.journal.domain.model.TimelineSortOrder
import com.chronicle.journal.domain.model.WritingActivityDay
import com.chronicle.journal.domain.policy.RecordEligibilityPolicy
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SearchAndAnalyticsRepository
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object FtsQuerySanitizer {
    private val stripCharsRegex = Regex("""["*\-():^+~{}\[\]\\/]+""")
    private val whitespaceRegex = Regex("""\s+""")

    fun sanitize(rawQuery: String): String? {
        val cleaned = stripCharsRegex.replace(rawQuery, " ").trim()
        if (cleaned.isEmpty()) return null
        val tokens = cleaned.split(whitespaceRegex)
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(16)
            .toList()
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { token ->
            "\"$token\"*"
        }
    }
}

object MarkdownWordCounter {
    private val codeFenceRegex = Regex("""```[\s\S]*?```""")
    private val linkRegex = Regex("""!?\[([^\]]*)]\([^)]*\)""")
    private val wordRegex = Regex("""[\p{L}\p{M}\p{N}]+""")

    fun countWords(markdown: String): Int {
        if (markdown.isBlank()) return 0
        val withoutFences = codeFenceRegex.replace(markdown) { match ->
            match.value.removePrefix("```").removeSuffix("```")
        }
        val withoutLinks = linkRegex.replace(withoutFences) { match ->
            match.groupValues[1]
        }
        return wordRegex.findAll(withoutLinks).count()
    }
}

data class StreakResult(
    val currentStreakDays: Int,
    val longestStreakDays: Int,
)

object StreakCalculator {
    fun calculate(publishedDates: Set<LocalDate>, today: LocalDate): StreakResult {
        if (publishedDates.isEmpty()) return StreakResult(0, 0)

        var current = 0
        var cursor = when {
            today in publishedDates -> today
            today.minusDays(1) in publishedDates -> today.minusDays(1)
            else -> null
        }
        while (cursor != null && cursor in publishedDates) {
            current++
            cursor = cursor.minusDays(1)
        }

        val sorted = publishedDates.sorted()
        var longest = 0
        var run = 0
        var prev: LocalDate? = null
        for (date in sorted) {
            run = if (prev != null && prev.plusDays(1) == date) run + 1 else 1
            if (run > longest) longest = run
            prev = date
        }

        return StreakResult(currentStreakDays = current, longestStreakDays = longest)
    }
}

object OnThisDayPolicy {
    fun matches(entryDate: LocalDate, today: LocalDate): Boolean {
        if (entryDate.year >= today.year) return false
        return entryDate.monthValue == today.monthValue && entryDate.dayOfMonth == today.dayOfMonth
    }
}

class RoomSearchAndAnalyticsRepository(
    private val database: ChronicleDatabase,
    private val searchAndAnalyticsDao: SearchAndAnalyticsDao,
    private val entryDao: JournalEntryDao,
    private val chapterDao: ChapterDao,
    private val lessonDao: LessonDao,
    private val decisionDao: DecisionDao,
    private val categoryDao: CategoryDao,
    private val clock: () -> Instant = { Instant.now() },
) : SearchAndAnalyticsRepository {

    override suspend fun getTimelinePage(
        spaceId: String?,
        sortOrder: TimelineSortOrder,
        limit: Int,
        offset: Int,
        entryType: EntryType?,
        chapterId: ChronicleId?,
    ): List<JournalEntry> = withContext(Dispatchers.IO) {
        val entities = when (sortOrder) {
            TimelineSortOrder.NEWEST_FIRST -> searchAndAnalyticsDao.getTimelinePageDesc(
                spaceId = spaceId,
                entryType = entryType?.stableId,
                chapterId = chapterId?.value,
                limit = limit,
                offset = offset,
            )
            TimelineSortOrder.OLDEST_FIRST -> searchAndAnalyticsDao.getTimelinePageAsc(
                spaceId = spaceId,
                entryType = entryType?.stableId,
                chapterId = chapterId?.value,
                limit = limit,
                offset = offset,
            )
        }
        entities.map { it.toDomain() }
    }

    override suspend fun getMonthlyCalendarCounts(
        yearMonth: YearMonth,
        spaceId: String?,
    ): List<CalendarDayCount> = withContext(Dispatchers.IO) {
        val prefix = "%04d-%02d".format(yearMonth.year, yearMonth.monthValue)
        searchAndAnalyticsDao.getMonthlyCalendarCounts(prefix, spaceId).map {
            CalendarDayCount(date = LocalDate.parse(it.date), count = it.entryCount)
        }
    }

    override suspend fun getEntriesForDate(
        date: LocalDate,
        spaceId: String?,
    ): List<JournalEntry> = withContext(Dispatchers.IO) {
        searchAndAnalyticsDao.getEntriesForDate(date.toString(), spaceId).map { it.toDomain() }
    }

    override suspend fun getOnThisDayMemories(today: LocalDate): List<OnThisDayMemory> =
        withContext(Dispatchers.IO) {
            val suffix = "%02d-%02d".format(today.monthValue, today.dayOfMonth)
            val yearPrefix = "%04d".format(today.year)
            searchAndAnalyticsDao.getOnThisDayCandidates(suffix, yearPrefix)
                .map { it.toDomain() }
                .filter { OnThisDayPolicy.matches(it.occurredDate, today) }
                .map { entry ->
                    OnThisDayMemory(
                        entry = entry,
                        yearsAgo = (today.year - entry.occurredDate.year).coerceAtLeast(1),
                    )
                }
        }

    override suspend fun getRandomEligibleMemory(
        today: LocalDate,
        recentIds: Set<ChronicleId>,
    ): JournalEntry? = withContext(Dispatchers.IO) {
        val todayStr = today.toString()
        val total = searchAndAnalyticsDao.countRandomMemoryCandidates(todayStr)
        if (total <= 0) return@withContext null

        val maxAttempts = minOf(total, 8)
        var fallback: JournalEntry? = null
        val triedOffsets = mutableSetOf<Int>()
        for (attempt in 0 until maxAttempts) {
            val offset = Random.nextInt(total)
            if (!triedOffsets.add(offset)) continue
            val candidate = searchAndAnalyticsDao.getRandomMemoryCandidateAt(todayStr, offset)?.toDomain()
                ?: continue
            if (fallback == null) fallback = candidate
            if (candidate.id !in recentIds) {
                return@withContext candidate
            }
        }
        fallback
    }

    override suspend fun setExcludeFromMemories(
        entryId: ChronicleId,
        excluded: Boolean,
    ): RepoResult<Unit> = withContext(Dispatchers.IO) {
        val existing = entryDao.getById(entryId.value)
            ?: return@withContext RepoResult.Failure(ChronicleError.ValidationFailure("Entry not found"))
        if (existing.status == EntryStatus.TRASHED.name) {
            return@withContext RepoResult.Failure(
                ChronicleError.ValidationFailure("Cannot update memory preference for trashed entry"),
            )
        }
        searchAndAnalyticsDao.setExcludeFromMemories(
            entryId = entryId.value,
            excluded = excluded,
            updatedAtUtc = clock().toEpochMilli(),
        )
        RepoResult.Success(Unit)
    }

    override suspend fun search(
        query: String,
        filters: SearchFilterState,
        limit: Int,
        offset: Int,
    ): List<SearchResultItem> = withContext(Dispatchers.IO) {
        val sanitizedFts = FtsQuerySanitizer.sanitize(query)
        val expandedChapterIds = filters.chapterId?.let { id ->
            if (filters.includeSubchapters) collectDescendantChapterIds(id.value) else listOf(id.value)
        }

        if (sanitizedFts != null) {
            val results = mutableListOf<SearchResultItem>()
            val entryResults = searchFtsEntries(sanitizedFts, filters, expandedChapterIds, limit, offset)
            results.addAll(entryResults)

            val hasEntryOnlyFilters = filters.entryTypes.isNotEmpty() ||
                filters.chapterId != null ||
                filters.collectionId != null ||
                filters.favoritesOnly ||
                filters.bookmarkedOnly ||
                filters.hasPhotosOnly ||
                filters.hasAudioOnly ||
                filters.hasDocumentsOnly ||
                filters.includeArchived

            if (!hasEntryOnlyFilters && results.size < limit) {
                val remaining = limit - results.size
                results.addAll(searchFtsLessons(sanitizedFts, filters, remaining, 0))
                if (results.size < limit) {
                    results.addAll(searchFtsDecisions(sanitizedFts, filters, limit - results.size, 0))
                }
            }

            return@withContext results
                .distinctBy { it.kind to it.id }
                .sortedByDescending { it.occurredDate }
                .take(limit)
        }

        if (filters.isEmpty) return@withContext emptyList()

        val (sql, args) = buildEntryFilterQuery(
            filters = filters,
            expandedChapterIds = expandedChapterIds,
            limit = limit,
            offset = offset,
        )
        searchAndAnalyticsDao.rawSearchEntriesNoText(SimpleSQLiteQuery(sql, args.toTypedArray()))
            .map { entity ->
                SearchResultItem(
                    id = ChronicleId(entity.id),
                    kind = SearchResultKind.JOURNAL_ENTRY,
                    title = entity.title?.ifBlank { "Untitled Entry" } ?: "Untitled Entry",
                    snippet = buildPreviewSnippet(entity.markdownBody),
                    occurredDate = LocalDate.parse(entity.occurredDate),
                    spaceId = entity.spaceId,
                    entryType = EntryType.fromStableId(entity.entryType),
                )
            }
    }

    override suspend fun rebuildSearchIndex(): Unit = withContext(Dispatchers.IO) {
        val entries = searchAndAnalyticsDao.getSearchableEntries()
        val entryTags = searchAndAnalyticsDao.getEntryTagsJoined().groupBy({ it.id }, { it.name })
        val entryChapters = searchAndAnalyticsDao.getEntryChaptersJoined().groupBy({ it.id }, { it.name })
        val entryCollections = searchAndAnalyticsDao.getEntryCollectionsJoined().groupBy({ it.id }, { it.name })
        val entryMedia = searchAndAnalyticsDao.getEntryMediaTextJoined().groupBy({ it.id }, { it.name })
        val entryLocations = searchAndAnalyticsDao.getEntryLocationsJoined().groupBy({ it.id }, { it.name })
        val entryReflections = searchAndAnalyticsDao.getReflectionMetadataJoined().groupBy({ it.id }, { it.name })
        val categoriesById = categoryDao.getAll().associateBy({ it.id }, { it.name })

        val lessons = lessonDao.getAll()
        val lessonTags = searchAndAnalyticsDao.getLessonTagsJoined().groupBy({ it.id }, { it.name })

        val decisions = decisionDao.getAll()
        val decisionTags = searchAndAnalyticsDao.getDecisionTagsJoined().groupBy({ it.id }, { it.name })
        val decisionReviews = searchAndAnalyticsDao.getCompletedDecisionReviewsJoined().groupBy({ it.id }, { it.name })

        val ftsRows = ArrayList<ChronicleSearchFtsEntity>(entries.size + lessons.size + decisions.size)

        for (e in entries) {
            val metaParts = buildList {
                e.categoryId?.let { categoriesById[it] }?.let(::add)
                entryTags[e.id]?.let(::addAll)
                entryChapters[e.id]?.let(::addAll)
                entryCollections[e.id]?.let(::addAll)
                entryMedia[e.id]?.let(::addAll)
                entryLocations[e.id]?.let(::addAll)
                entryReflections[e.id]?.let(::addAll)
            }.filter { it.isNotBlank() }

            ftsRows.add(
                ChronicleSearchFtsEntity(
                    recordId = e.id,
                    recordKind = SearchResultKind.JOURNAL_ENTRY.name,
                    spaceId = e.spaceId,
                    occurredDate = e.occurredDate,
                    titleText = e.title.orEmpty(),
                    bodyText = e.markdownBody,
                    metadataText = metaParts.joinToString(" "),
                ),
            )
        }

        for (l in lessons) {
            val metaParts = buildList {
                l.categoryId?.let { categoriesById[it] }?.let(::add)
                lessonTags[l.id]?.let(::addAll)
            }.filter { it.isNotBlank() }

            val body = listOfNotNull(
                l.description,
                l.contextText,
                l.practicalTakeaway,
                l.sourceExcerpt,
            ).joinToString("\n")

            ftsRows.add(
                ChronicleSearchFtsEntity(
                    recordId = l.id,
                    recordKind = SearchResultKind.LESSON.name,
                    spaceId = l.spaceId,
                    occurredDate = Instant.ofEpochMilli(l.createdAtUtc)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate()
                        .toString(),
                    titleText = l.title,
                    bodyText = body,
                    metadataText = metaParts.joinToString(" "),
                ),
            )
        }

        for (d in decisions) {
            val metaParts = buildList {
                d.categoryId?.let { categoriesById[it] }?.let(::add)
                decisionTags[d.id]?.let(::addAll)
                decisionReviews[d.id]?.let(::addAll)
            }.filter { it.isNotBlank() }

            val body = listOfNotNull(
                d.contextStatement,
                d.chosenOption,
                d.rationale,
                d.assumptions,
                d.expectedOutcome,
                d.risks,
            ).joinToString("\n")

            ftsRows.add(
                ChronicleSearchFtsEntity(
                    recordId = d.id,
                    recordKind = SearchResultKind.DECISION.name,
                    spaceId = d.spaceId,
                    occurredDate = d.decisionDate,
                    titleText = d.title,
                    bodyText = body,
                    metadataText = metaParts.joinToString(" "),
                ),
            )
        }

        database.withTransaction {
            searchAndAnalyticsDao.clearSearchFts()
            ftsRows.chunked(500).forEach { batch ->
                searchAndAnalyticsDao.insertSearchFtsBatch(batch)
            }
        }
    }

    override suspend fun getWritingActivityForYear(
        year: Int,
        spaceId: String?,
    ): List<WritingActivityDay> = withContext(Dispatchers.IO) {
        val timestamps = searchAndAnalyticsDao.getPublishedTimestamps(spaceId)
        val countsByDate = HashMap<LocalDate, Int>()
        for (item in timestamps) {
            val zone = runCatching { ZoneId.of(item.occurredZoneId) }.getOrElse { ZoneId.systemDefault() }
            val localDate = Instant.ofEpochMilli(item.publishedAtUtc).atZone(zone).toLocalDate()
            if (localDate.year == year) {
                countsByDate[localDate] = (countsByDate[localDate] ?: 0) + 1
            }
        }
        countsByDate.entries
            .sortedBy { it.key }
            .map { WritingActivityDay(date = it.key, count = it.value) }
    }

    override suspend fun getJournalStatistics(
        today: LocalDate,
        spaceId: String?,
    ): JournalStatistics = withContext(Dispatchers.IO) {
        val publishedCount = searchAndAnalyticsDao.countEntriesByStatus(EntryStatus.PUBLISHED.name, spaceId)
        val archivedCount = searchAndAnalyticsDao.countEntriesByStatus(EntryStatus.ARCHIVED.name, spaceId)

        val timestamps = searchAndAnalyticsDao.getPublishedTimestamps(spaceId)
        val allPublishedDates = HashSet<LocalDate>(timestamps.size)
        var entriesThisMonth = 0
        var entriesThisYear = 0
        val activeDatesThisMonth = HashSet<LocalDate>()
        val activeDatesThisYear = HashSet<LocalDate>()

        for (item in timestamps) {
            val zone = runCatching { ZoneId.of(item.occurredZoneId) }.getOrElse { ZoneId.systemDefault() }
            val localDate = Instant.ofEpochMilli(item.publishedAtUtc).atZone(zone).toLocalDate()
            allPublishedDates.add(localDate)
            if (localDate.year == today.year) {
                entriesThisYear++
                activeDatesThisYear.add(localDate)
                if (localDate.monthValue == today.monthValue) {
                    entriesThisMonth++
                    activeDatesThisMonth.add(localDate)
                }
            }
        }

        val streaks = StreakCalculator.calculate(allPublishedDates, today)

        var totalWords = 0L
        var totalEligibleEntries = 0
        var offset = 0
        val pageSize = 1000
        while (true) {
            val page = searchAndAnalyticsDao.getEntryBodiesPage(spaceId, pageSize, offset)
            if (page.isEmpty()) break
            for (row in page) {
                totalWords += MarkdownWordCounter.countWords(row.markdownBody)
                totalEligibleEntries++
            }
            if (page.size < pageSize) break
            offset += pageSize
        }

        val averageWords = if (totalEligibleEntries > 0) (totalWords / totalEligibleEntries).toInt() else 0

        val typeCounts = searchAndAnalyticsDao.getEntryTypeCounts(spaceId)
            .associate { EntryType.fromStableId(it.entryType) to it.count }

        val spaceCounts = searchAndAnalyticsDao.getSpaceCounts()
            .associate { it.spaceId to it.count }

        val mediaStats = searchAndAnalyticsDao.getUniqueMediaStats(spaceId)
        var photoCount = 0
        var audioCount = 0
        var documentCount = 0
        var totalMediaBytes = 0L
        for (stat in mediaStats) {
            totalMediaBytes += stat.totalBytes
            when (stat.mediaType) {
                AttachmentKind.PHOTOGRAPH.storageType -> photoCount += stat.distinctCount
                AttachmentKind.AUDIO.storageType -> audioCount += stat.distinctCount
                AttachmentKind.DOCUMENT.storageType -> documentCount += stat.distinctCount
            }
        }

        JournalStatistics(
            totalPublishedEntries = publishedCount,
            totalArchivedEntries = archivedCount,
            entriesThisMonth = entriesThisMonth,
            entriesThisYear = entriesThisYear,
            totalWords = totalWords,
            averageWordsPerEntry = averageWords,
            activeWritingDays = allPublishedDates.size,
            currentStreakDays = streaks.currentStreakDays,
            longestStreakDays = streaks.longestStreakDays,
            activeDaysThisMonth = activeDatesThisMonth.size,
            activeDaysThisYear = activeDatesThisYear.size,
            personalEntries = spaceCounts["personal"] ?: 0,
            professionalEntries = spaceCounts["professional"] ?: 0,
            photoCount = photoCount,
            audioCount = audioCount,
            documentCount = documentCount,
            totalAttachmentBytes = totalMediaBytes,
            reflectionCount = searchAndAnalyticsDao.countReflections(spaceId),
            lessonCount = searchAndAnalyticsDao.countLessons(spaceId),
            decisionCount = searchAndAnalyticsDao.countDecisions(spaceId),
            completedReviewCount = searchAndAnalyticsDao.countCompletedDecisionReviews(spaceId),
            entryTypeCounts = typeCounts,
        )
    }

    override suspend fun getChapterStatistics(
        chapterId: ChronicleId,
        includeDescendants: Boolean,
    ): ChapterStatistics? = withContext(Dispatchers.IO) {
        val chapter = chapterDao.getById(chapterId.value) ?: return@withContext null
        val directIds = searchAndAnalyticsDao.getChapterEntryIds(listOf(chapter.id))
        val directEligible = if (directIds.isEmpty()) {
            emptyList()
        } else {
            directIds.chunked(500).flatMap { searchAndAnalyticsDao.getEligibleEntriesByIds(it) }
        }

        val allChapterIds = if (includeDescendants) {
            collectDescendantChapterIds(chapter.id)
        } else {
            listOf(chapter.id)
        }
        val combinedIds = if (allChapterIds.size == 1) {
            directIds
        } else {
            allChapterIds.chunked(500).flatMap { searchAndAnalyticsDao.getChapterEntryIds(it) }.distinct()
        }

        val combinedEligible = if (combinedIds.isEmpty()) {
            emptyList()
        } else {
            combinedIds.chunked(500).flatMap { searchAndAnalyticsDao.getEligibleEntriesByIds(it) }
        }

        val eligibleIds = combinedEligible.map { it.id }
        var totalWords = 0L
        val typeCounts = HashMap<EntryType, Int>()
        var earliest: LocalDate? = null
        var latest: LocalDate? = null

        for (entry in combinedEligible) {
            totalWords += MarkdownWordCounter.countWords(entry.markdownBody)
            val type = EntryType.fromStableId(entry.entryType)
            typeCounts[type] = (typeCounts[type] ?: 0) + 1
            val date = LocalDate.parse(entry.occurredDate)
            if (earliest == null || date < earliest) earliest = date
            if (latest == null || date > latest) latest = date
        }

        var photoCount = 0
        var audioCount = 0
        var documentCount = 0
        if (eligibleIds.isNotEmpty()) {
            val mediaStats = eligibleIds.chunked(500).flatMap {
                searchAndAnalyticsDao.getUniqueMediaStatsForEntries(it)
            }
            for (stat in mediaStats) {
                when (stat.mediaType) {
                    AttachmentKind.PHOTOGRAPH.storageType -> photoCount += stat.distinctCount
                    AttachmentKind.AUDIO.storageType -> audioCount += stat.distinctCount
                    AttachmentKind.DOCUMENT.storageType -> documentCount += stat.distinctCount
                }
            }
        }

        val lessonCount = if (eligibleIds.isEmpty()) {
            0
        } else {
            eligibleIds.chunked(500).sumOf { searchAndAnalyticsDao.countLessonsForEntries(it) }
        }

        ChapterStatistics(
            chapterId = chapterId,
            directEntryCount = directEligible.size,
            totalWithDescendantsCount = combinedEligible.size,
            earliestEntryDate = earliest,
            latestEntryDate = latest,
            totalWords = totalWords,
            photoCount = photoCount,
            audioCount = audioCount,
            documentCount = documentCount,
            associatedLessonCount = lessonCount,
            entryTypeCounts = typeCounts,
        )
    }

    override suspend fun getTagAnalytics(spaceId: String?): List<TagAnalyticsItem> =
        withContext(Dispatchers.IO) {
            searchAndAnalyticsDao.getTagAnalytics(spaceId).map { row ->
                TagAnalyticsItem(
                    tag = Tag(
                        id = ChronicleId(row.tagId),
                        name = row.tagName,
                        createdAtUtc = Instant.EPOCH,
                    ),
                    count = row.entryCount,
                )
            }
        }

    override suspend fun getCategoryAnalytics(spaceId: String?): List<CategoryAnalyticsItem> =
        withContext(Dispatchers.IO) {
            searchAndAnalyticsDao.getCategoryAnalytics(spaceId).map { row ->
                CategoryAnalyticsItem(
                    category = Category(
                        id = ChronicleId(row.categoryId ?: "uncategorized"),
                        name = row.categoryName,
                        createdAtUtc = Instant.EPOCH,
                    ),
                    count = row.entryCount,
                )
            }
        }

    private suspend fun collectDescendantChapterIds(rootId: String): List<String> {
        val allChapters = chapterDao.getAll()
        val childrenByParent = allChapters.groupBy { it.parentChapterId }
        val result = mutableListOf<String>()
        val queue = ArrayDeque<String>()
        val visited = HashSet<String>()
        queue.add(rootId)
        visited.add(rootId)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            result.add(current)
            for (child in childrenByParent[current].orEmpty()) {
                if (visited.add(child.id)) {
                    queue.add(child.id)
                }
            }
        }
        return result
    }

    private suspend fun searchFtsEntries(
        sanitizedFts: String,
        filters: SearchFilterState,
        expandedChapterIds: List<String>?,
        limit: Int,
        offset: Int,
    ): List<SearchResultItem> {
        val args = mutableListOf<Any>()
        val sb = StringBuilder()
        sb.append(
            """
            SELECT f.recordId AS recordId,
                   f.recordKind AS recordKind,
                   f.spaceId AS spaceId,
                   f.occurredDate AS occurredDate,
                   f.titleText AS titleText,
                   snippet(chronicle_search_fts, '[', ']', '...', -1, 18) AS snippetText
            FROM chronicle_search_fts f
            INNER JOIN journal_entries je ON f.recordId = je.id
            WHERE f.recordKind = 'JOURNAL_ENTRY'
              AND chronicle_search_fts MATCH ?
            """.trimIndent(),
        )
        args.add(sanitizedFts)
        appendEntryFilterClauses(sb, args, filters, expandedChapterIds)
        sb.append(" ORDER BY je.occurredDate DESC, je.publishedAtUtc DESC LIMIT ? OFFSET ?")
        args.add(limit)
        args.add(offset)

        return searchAndAnalyticsDao.rawSearchFts(SimpleSQLiteQuery(sb.toString(), args.toTypedArray()))
            .map { hit ->
                SearchResultItem(
                    id = ChronicleId(hit.recordId),
                    kind = SearchResultKind.JOURNAL_ENTRY,
                    title = hit.titleText.ifBlank { "Untitled Entry" },
                    snippet = hit.snippetText.ifBlank { hit.titleText },
                    occurredDate = LocalDate.parse(hit.occurredDate),
                    spaceId = hit.spaceId,
                    entryType = null,
                )
            }
    }

    private suspend fun searchFtsLessons(
        sanitizedFts: String,
        filters: SearchFilterState,
        limit: Int,
        offset: Int,
    ): List<SearchResultItem> {
        if (limit <= 0) return emptyList()
        val args = mutableListOf<Any>()
        val sb = StringBuilder()
        sb.append(
            """
            SELECT f.recordId AS recordId,
                   f.recordKind AS recordKind,
                   f.spaceId AS spaceId,
                   f.occurredDate AS occurredDate,
                   f.titleText AS titleText,
                   snippet(chronicle_search_fts, '[', ']', '...', -1, 18) AS snippetText
            FROM chronicle_search_fts f
            INNER JOIN lessons l ON f.recordId = l.id
            WHERE f.recordKind = 'LESSON'
              AND chronicle_search_fts MATCH ?
            """.trimIndent(),
        )
        args.add(sanitizedFts)
        filters.spaceFilter.spaceId?.let {
            sb.append(" AND l.spaceId = ?")
            args.add(it)
        }
        filters.categoryId?.let {
            sb.append(" AND l.categoryId = ?")
            args.add(it.value)
        }
        if (filters.tagIds.isNotEmpty()) {
            if (filters.matchAllTags) {
                for (tagId in filters.tagIds) {
                    sb.append(" AND EXISTS (SELECT 1 FROM lesson_tag_cross_ref ltc WHERE ltc.lessonId = l.id AND ltc.tagId = ?)")
                    args.add(tagId.value)
                }
            } else {
                val placeholders = filters.tagIds.joinToString(",") { "?" }
                sb.append(" AND EXISTS (SELECT 1 FROM lesson_tag_cross_ref ltc WHERE ltc.lessonId = l.id AND ltc.tagId IN ($placeholders))")
                filters.tagIds.forEach { args.add(it.value) }
            }
        }
        filters.startDate?.let {
            sb.append(" AND f.occurredDate >= ?")
            args.add(it.toString())
        }
        filters.endDate?.let {
            sb.append(" AND f.occurredDate <= ?")
            args.add(it.toString())
        }
        sb.append(" ORDER BY l.updatedAtUtc DESC LIMIT ? OFFSET ?")
        args.add(limit)
        args.add(offset)

        return searchAndAnalyticsDao.rawSearchFts(SimpleSQLiteQuery(sb.toString(), args.toTypedArray()))
            .map { hit ->
                SearchResultItem(
                    id = ChronicleId(hit.recordId),
                    kind = SearchResultKind.LESSON,
                    title = hit.titleText.ifBlank { "Untitled Lesson" },
                    snippet = hit.snippetText.ifBlank { hit.titleText },
                    occurredDate = LocalDate.parse(hit.occurredDate),
                    spaceId = hit.spaceId,
                    entryType = null,
                )
            }
    }

    private suspend fun searchFtsDecisions(
        sanitizedFts: String,
        filters: SearchFilterState,
        limit: Int,
        offset: Int,
    ): List<SearchResultItem> {
        if (limit <= 0) return emptyList()
        val args = mutableListOf<Any>()
        val sb = StringBuilder()
        sb.append(
            """
            SELECT f.recordId AS recordId,
                   f.recordKind AS recordKind,
                   f.spaceId AS spaceId,
                   f.occurredDate AS occurredDate,
                   f.titleText AS titleText,
                   snippet(chronicle_search_fts, '[', ']', '...', -1, 18) AS snippetText
            FROM chronicle_search_fts f
            INNER JOIN decisions d ON f.recordId = d.id
            WHERE f.recordKind = 'DECISION'
              AND chronicle_search_fts MATCH ?
            """.trimIndent(),
        )
        args.add(sanitizedFts)
        filters.spaceFilter.spaceId?.let {
            sb.append(" AND d.spaceId = ?")
            args.add(it)
        }
        filters.categoryId?.let {
            sb.append(" AND d.categoryId = ?")
            args.add(it.value)
        }
        if (filters.tagIds.isNotEmpty()) {
            if (filters.matchAllTags) {
                for (tagId in filters.tagIds) {
                    sb.append(" AND EXISTS (SELECT 1 FROM decision_tag_cross_ref dtc WHERE dtc.decisionId = d.id AND dtc.tagId = ?)")
                    args.add(tagId.value)
                }
            } else {
                val placeholders = filters.tagIds.joinToString(",") { "?" }
                sb.append(" AND EXISTS (SELECT 1 FROM decision_tag_cross_ref dtc WHERE dtc.decisionId = d.id AND dtc.tagId IN ($placeholders))")
                filters.tagIds.forEach { args.add(it.value) }
            }
        }
        filters.startDate?.let {
            sb.append(" AND d.decisionDate >= ?")
            args.add(it.toString())
        }
        filters.endDate?.let {
            sb.append(" AND d.decisionDate <= ?")
            args.add(it.toString())
        }
        sb.append(" ORDER BY d.decisionDate DESC, d.updatedAtUtc DESC LIMIT ? OFFSET ?")
        args.add(limit)
        args.add(offset)

        return searchAndAnalyticsDao.rawSearchFts(SimpleSQLiteQuery(sb.toString(), args.toTypedArray()))
            .map { hit ->
                SearchResultItem(
                    id = ChronicleId(hit.recordId),
                    kind = SearchResultKind.DECISION,
                    title = hit.titleText.ifBlank { "Untitled Decision" },
                    snippet = hit.snippetText.ifBlank { hit.titleText },
                    occurredDate = LocalDate.parse(hit.occurredDate),
                    spaceId = hit.spaceId,
                    entryType = null,
                )
            }
    }

    private fun buildEntryFilterQuery(
        filters: SearchFilterState,
        expandedChapterIds: List<String>?,
        limit: Int,
        offset: Int,
    ): Pair<String, List<Any>> {
        val args = mutableListOf<Any>()
        val sb = StringBuilder("SELECT je.* FROM journal_entries je WHERE 1=1")
        appendEntryFilterClauses(sb, args, filters, expandedChapterIds)
        sb.append(" ORDER BY je.occurredDate DESC, COALESCE(je.occurredTime, '23:59:59') DESC, je.publishedAtUtc DESC LIMIT ? OFFSET ?")
        args.add(limit)
        args.add(offset)
        return sb.toString() to args
    }

    private fun appendEntryFilterClauses(
        sb: StringBuilder,
        args: MutableList<Any>,
        filters: SearchFilterState,
        expandedChapterIds: List<String>?,
    ) {
        if (filters.includeArchived) {
            sb.append(" AND je.status IN ('PUBLISHED', 'ARCHIVED')")
        } else {
            sb.append(" AND je.status = 'PUBLISHED'")
        }
        sb.append(" AND NOT EXISTS (SELECT 1 FROM future_letters fl WHERE fl.entryId = je.id AND fl.status = 'SEALED')")

        filters.spaceFilter.spaceId?.let {
            sb.append(" AND je.spaceId = ?")
            args.add(it)
        }
        if (filters.entryTypes.isNotEmpty()) {
            val placeholders = filters.entryTypes.joinToString(",") { "?" }
            sb.append(" AND je.entryType IN ($placeholders)")
            filters.entryTypes.forEach { args.add(it.stableId) }
        }
        if (!expandedChapterIds.isNullOrEmpty()) {
            val placeholders = expandedChapterIds.joinToString(",") { "?" }
            sb.append(" AND EXISTS (SELECT 1 FROM entry_chapter_cross_ref ecc WHERE ecc.entryId = je.id AND ecc.chapterId IN ($placeholders))")
            args.addAll(expandedChapterIds)
        }
        filters.collectionId?.let {
            sb.append(" AND EXISTS (SELECT 1 FROM entry_collection_cross_ref ecol WHERE ecol.entryId = je.id AND ecol.collectionId = ?)")
            args.add(it.value)
        }
        filters.categoryId?.let {
            if (it.value == "uncategorized") {
                sb.append(" AND je.categoryId IS NULL")
            } else {
                sb.append(" AND je.categoryId = ?")
                args.add(it.value)
            }
        }
        if (filters.tagIds.isNotEmpty()) {
            if (filters.matchAllTags) {
                for (tagId in filters.tagIds) {
                    sb.append(" AND EXISTS (SELECT 1 FROM entry_tag_cross_ref etc WHERE etc.entryId = je.id AND etc.tagId = ?)")
                    args.add(tagId.value)
                }
            } else {
                val placeholders = filters.tagIds.joinToString(",") { "?" }
                sb.append(" AND EXISTS (SELECT 1 FROM entry_tag_cross_ref etc WHERE etc.entryId = je.id AND etc.tagId IN ($placeholders))")
                filters.tagIds.forEach { args.add(it.value) }
            }
        }
        filters.startDate?.let {
            sb.append(" AND je.occurredDate >= ?")
            args.add(it.toString())
        }
        filters.endDate?.let {
            sb.append(" AND je.occurredDate <= ?")
            args.add(it.toString())
        }
        if (filters.favoritesOnly) {
            sb.append(" AND je.isFavorite = 1")
        }
        if (filters.bookmarkedOnly) {
            sb.append(" AND je.isBookmarked = 1")
        }
        if (filters.hasPhotosOnly) {
            sb.append(" AND EXISTS (SELECT 1 FROM entry_attachment_cross_ref eac INNER JOIN attachments a ON eac.attachmentId = a.id WHERE eac.entryId = je.id AND a.mediaType = 'PHOTOGRAPH')")
        }
        if (filters.hasAudioOnly) {
            sb.append(" AND EXISTS (SELECT 1 FROM entry_attachment_cross_ref eac INNER JOIN attachments a ON eac.attachmentId = a.id WHERE eac.entryId = je.id AND a.mediaType = 'AUDIO')")
        }
        if (filters.hasDocumentsOnly) {
            sb.append(" AND EXISTS (SELECT 1 FROM entry_attachment_cross_ref eac INNER JOIN attachments a ON eac.attachmentId = a.id WHERE eac.entryId = je.id AND a.mediaType = 'DOCUMENT')")
        }
    }

    private fun buildPreviewSnippet(body: String): String {
        val compact = body.replace('\n', ' ').replace(Regex("""\s+"""), " ").trim()
        return if (compact.length <= 140) compact else compact.take(137) + "..."
    }
}
