package com.chronicle.journal.data.repository

import androidx.room.withTransaction
import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.database.ChronicleDatabase
import com.chronicle.journal.core.database.DecisionDao
import com.chronicle.journal.core.database.DecisionEntity
import com.chronicle.journal.core.database.DecisionReviewEntity
import com.chronicle.journal.core.database.DecisionTagCrossRef
import com.chronicle.journal.core.database.FutureLetterDao
import com.chronicle.journal.core.database.FutureLetterEntity
import com.chronicle.journal.core.database.JournalEntryDao
import com.chronicle.journal.core.database.JournalEntryEntity
import com.chronicle.journal.core.database.LessonDao
import com.chronicle.journal.core.database.LessonEntity
import com.chronicle.journal.core.database.LessonTagCrossRef
import com.chronicle.journal.core.database.ReflectionDao
import com.chronicle.journal.core.database.ReflectionEntryRow
import com.chronicle.journal.core.database.ReflectionMetadataEntity
import com.chronicle.journal.core.work.LocalReminderScheduler
import com.chronicle.journal.domain.model.DecisionRecord
import com.chronicle.journal.domain.model.DecisionReview
import com.chronicle.journal.domain.model.DecisionReviewStatus
import com.chronicle.journal.domain.model.DecisionStatus
import com.chronicle.journal.domain.model.EntryStatus
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.FutureLetter
import com.chronicle.journal.domain.model.FutureLetterStatus
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.model.Lesson
import com.chronicle.journal.domain.model.ReflectionKind
import com.chronicle.journal.domain.model.ReflectionSummary
import com.chronicle.journal.domain.model.ReminderKind
import com.chronicle.journal.domain.model.Tag
import com.chronicle.journal.domain.repository.DecisionRepository
import com.chronicle.journal.domain.repository.FutureLetterRepository
import com.chronicle.journal.domain.repository.LessonRepository
import com.chronicle.journal.domain.repository.ReflectionRepository
import com.chronicle.journal.domain.repository.RepoResult
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class RoomReflectionRepository(
    private val reflectionDao: ReflectionDao,
    private val entryDao: JournalEntryDao,
    private val clockProvider: ClockProvider,
) : ReflectionRepository {

    private val json = Json { ignoreUnknownKeys = true }

    override fun observeReflections(kind: ReflectionKind?, spaceId: String?): Flow<List<ReflectionSummary>> =
        reflectionDao.observeReflections(kind?.name, spaceId).map { rows -> rows.map { it.toDomain() } }

    override fun observeForEntry(entryId: ChronicleId): Flow<ReflectionSummary?> =
        reflectionDao.observeForEntry(entryId.value).map { meta ->
            val entry = meta?.let { entryDao.getById(it.entryId) } ?: return@map null
            ReflectionSummary(
                entryId = ChronicleId(entry.id),
                title = entry.title,
                entryType = EntryType.fromStableId(entry.entryType),
                spaceId = entry.spaceId,
                occurredDate = LocalDate.parse(entry.occurredDate),
                status = EntryStatus.valueOf(entry.status),
                kind = ReflectionKind.fromRaw(meta.reflectionKind),
                periodStartDate = LocalDate.parse(meta.periodStartDate),
                periodEndDate = LocalDate.parse(meta.periodEndDate),
                systemTemplateId = meta.systemTemplateId,
                templateTitleSnapshot = meta.templateTitleSnapshot,
                referencedEntryIds = decodeIds(meta.referencedEntryIdsJson),
                isCompleted = meta.isCompleted,
                createdAtUtc = Instant.ofEpochMilli(meta.createdAtUtc),
                updatedAtUtc = Instant.ofEpochMilli(meta.updatedAtUtc),
            )
        }

    override suspend fun findByKindAndPeriod(kind: ReflectionKind, periodStartDate: LocalDate): ReflectionSummary? {
        val meta = reflectionDao.findByKindAndPeriod(kind.name, periodStartDate.toString()) ?: return null
        val entry = entryDao.getById(meta.entryId) ?: return null
        return ReflectionSummary(
            entryId = ChronicleId(entry.id),
            title = entry.title,
            entryType = EntryType.fromStableId(entry.entryType),
            spaceId = entry.spaceId,
            occurredDate = LocalDate.parse(entry.occurredDate),
            status = EntryStatus.valueOf(entry.status),
            kind = ReflectionKind.fromRaw(meta.reflectionKind),
            periodStartDate = LocalDate.parse(meta.periodStartDate),
            periodEndDate = LocalDate.parse(meta.periodEndDate),
            systemTemplateId = meta.systemTemplateId,
            templateTitleSnapshot = meta.templateTitleSnapshot,
            referencedEntryIds = decodeIds(meta.referencedEntryIdsJson),
            isCompleted = meta.isCompleted,
            createdAtUtc = Instant.ofEpochMilli(meta.createdAtUtc),
            updatedAtUtc = Instant.ofEpochMilli(meta.updatedAtUtc),
        )
    }

    override suspend fun saveReflectionMetadata(
        entryId: ChronicleId,
        kind: ReflectionKind,
        periodStartDate: LocalDate,
        periodEndDate: LocalDate,
        systemTemplateId: String?,
        templateTitleSnapshot: String?,
        referencedEntryIds: List<ChronicleId>,
        isCompleted: Boolean,
    ): RepoResult<Unit> = try {
        val existing = reflectionDao.getForEntry(entryId.value)
        val now = clockProvider.nowInstant().toEpochMilli()
        reflectionDao.upsert(
            ReflectionMetadataEntity(
                entryId = entryId.value,
                reflectionKind = kind.name,
                periodStartDate = periodStartDate.toString(),
                periodEndDate = periodEndDate.toString(),
                systemTemplateId = systemTemplateId ?: existing?.systemTemplateId,
                templateTitleSnapshot = templateTitleSnapshot ?: existing?.templateTitleSnapshot,
                referencedEntryIdsJson = json.encodeToString(referencedEntryIds.map { it.value }),
                isCompleted = isCompleted,
                createdAtUtc = existing?.createdAtUtc ?: now,
                updatedAtUtc = now,
            ),
        )
        RepoResult.Success(Unit)
    } catch (_: Throwable) {
        RepoResult.Failure(ChronicleError.DatabaseFailure())
    }

    override suspend fun getEntriesInPeriod(startDate: LocalDate, endDate: LocalDate, limit: Int): List<JournalEntry> =
        entryDao.getPublishedInDateRange(startDate.toString(), endDate.toString(), limit).map { it.toSimpleEntry() }

    override fun observeEntryCountOnDate(date: LocalDate): Flow<Int> =
        entryDao.observeCountOnDate(date.toString())

    private fun decodeIds(raw: String): List<ChronicleId> =
        runCatching { json.decodeFromString<List<String>>(raw).map(::ChronicleId) }.getOrDefault(emptyList())

    private fun ReflectionEntryRow.toDomain(): ReflectionSummary = ReflectionSummary(
        entryId = ChronicleId(entryId),
        title = title,
        entryType = EntryType.fromStableId(entryType),
        spaceId = spaceId,
        occurredDate = LocalDate.parse(occurredDate),
        status = EntryStatus.valueOf(status),
        kind = ReflectionKind.fromRaw(reflectionKind),
        periodStartDate = LocalDate.parse(periodStartDate),
        periodEndDate = LocalDate.parse(periodEndDate),
        systemTemplateId = systemTemplateId,
        templateTitleSnapshot = templateTitleSnapshot,
        referencedEntryIds = decodeIds(referencedEntryIdsJson),
        isCompleted = isCompleted,
        createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
        updatedAtUtc = Instant.ofEpochMilli(updatedAtUtc),
    )

    private fun JournalEntryEntity.toSimpleEntry(): JournalEntry = JournalEntry(
        id = ChronicleId(id),
        title = title,
        markdownBody = markdownBody,
        entryType = EntryType.fromStableId(entryType),
        spaceId = spaceId,
        occurredDate = LocalDate.parse(occurredDate),
        occurredTime = occurredTime?.let(LocalTime::parse),
        occurredZoneId = ZoneId.of(occurredZoneId),
        createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
        updatedAtUtc = Instant.ofEpochMilli(updatedAtUtc),
        publishedAtUtc = publishedAtUtc?.let(Instant::ofEpochMilli),
        status = EntryStatus.valueOf(status),
        templateId = templateId?.let(::ChronicleId),
        templateVersion = templateVersion,
        version = version,
        currentRevisionId = currentRevisionId?.let(::ChronicleId),
        isFavorite = isFavorite,
        isBookmarked = isBookmarked,
        categoryId = categoryId?.let(::ChronicleId),
        archivedAtUtc = archivedAtUtc?.let(Instant::ofEpochMilli),
        deletedAtUtc = deletedAtUtc?.let(Instant::ofEpochMilli),
        preTrashStatus = preTrashStatus?.let(EntryStatus::valueOf),
    )
}

class RoomLessonRepository(
    private val database: ChronicleDatabase,
    private val lessonDao: LessonDao,
    private val clockProvider: ClockProvider,
) : LessonRepository {

    override fun observeLessons(spaceId: String?, categoryId: ChronicleId?): Flow<List<Lesson>> =
        lessonDao.observeLessons(spaceId, categoryId?.value).map { list -> list.map { it.toDomain() } }

    override fun observeLessonsForEntry(entryId: ChronicleId): Flow<List<Lesson>> =
        lessonDao.observeLessonsForEntry(entryId.value).map { list -> list.map { it.toDomain() } }

    override fun observeLesson(lessonId: ChronicleId): Flow<Lesson?> =
        lessonDao.observeById(lessonId.value).map { it?.toDomain() }

    override fun observeTagsForLesson(lessonId: ChronicleId): Flow<List<Tag>> =
        lessonDao.observeTagsForLesson(lessonId.value).map { tags ->
            tags.map { Tag(ChronicleId(it.id), it.name, Instant.ofEpochMilli(it.createdAtUtc)) }
        }

    override suspend fun getLesson(lessonId: ChronicleId): Lesson? =
        lessonDao.getById(lessonId.value)?.toDomain()

    override suspend fun saveLesson(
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
    ): RepoResult<Lesson> {
        val cleanTitle = title.trim()
        val cleanDesc = description.trim()
        if (cleanTitle.isEmpty() || cleanDesc.isEmpty()) {
            return RepoResult.Failure(ChronicleError.ValidationFailure("Lesson title and description are required."))
        }
        return try {
            val saved = database.withTransaction {
                val now = clockProvider.nowInstant().toEpochMilli()
                val existing = existingId?.let { lessonDao.getById(it.value) }
                val id = existing?.id ?: (existingId ?: ChronicleId.random()).value
                val entity = LessonEntity(
                    id = id,
                    title = cleanTitle,
                    description = cleanDesc,
                    contextText = contextText?.trim()?.takeIf { it.isNotEmpty() },
                    practicalTakeaway = practicalTakeaway?.trim()?.takeIf { it.isNotEmpty() },
                    sourceEntryId = sourceEntryId?.value ?: existing?.sourceEntryId,
                    sourceRevisionId = sourceRevisionId?.value ?: existing?.sourceRevisionId,
                    sourceExcerpt = sourceExcerpt?.trim()?.takeIf { it.isNotEmpty() } ?: existing?.sourceExcerpt,
                    categoryId = categoryId?.value,
                    spaceId = spaceId.ifBlank { "personal" },
                    isFavorite = isFavorite,
                    createdAtUtc = existing?.createdAtUtc ?: now,
                    updatedAtUtc = now,
                )
                lessonDao.upsert(entity)
                val existingTags = lessonDao.getAllTagCrossRefs().filter { it.lessonId == id }.map { it.tagId }.toSet()
                val desiredTags = tagIds.map { it.value }.toSet()
                (existingTags - desiredTags).forEach { lessonDao.removeTagRef(id, it) }
                (desiredTags - existingTags).forEach { lessonDao.addTagRef(LessonTagCrossRef(id, it)) }
                entity.toDomain()
            }
            RepoResult.Success(saved)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun setFavorite(lessonId: ChronicleId, isFavorite: Boolean): RepoResult<Unit> = try {
        val existing = lessonDao.getById(lessonId.value)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Lesson not found."))
        lessonDao.upsert(existing.copy(isFavorite = isFavorite, updatedAtUtc = clockProvider.nowInstant().toEpochMilli()))
        RepoResult.Success(Unit)
    } catch (_: Throwable) {
        RepoResult.Failure(ChronicleError.DatabaseFailure())
    }

    override suspend fun deleteLesson(lessonId: ChronicleId): RepoResult<Unit> = try {
        lessonDao.deleteById(lessonId.value)
        RepoResult.Success(Unit)
    } catch (_: Throwable) {
        RepoResult.Failure(ChronicleError.DatabaseFailure())
    }

    private fun LessonEntity.toDomain(): Lesson = Lesson(
        id = ChronicleId(id),
        title = title,
        description = description,
        contextText = contextText,
        practicalTakeaway = practicalTakeaway,
        sourceEntryId = sourceEntryId?.let(::ChronicleId),
        sourceRevisionId = sourceRevisionId?.let(::ChronicleId),
        sourceExcerpt = sourceExcerpt,
        categoryId = categoryId?.let(::ChronicleId),
        spaceId = spaceId,
        isFavorite = isFavorite,
        createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
        updatedAtUtc = Instant.ofEpochMilli(updatedAtUtc),
    )
}

class RoomDecisionRepository(
    private val database: ChronicleDatabase,
    private val decisionDao: DecisionDao,
    private val reminderScheduler: LocalReminderScheduler?,
    private val clockProvider: ClockProvider,
) : DecisionRepository {

    private val json = Json { ignoreUnknownKeys = true }

    override fun observeDecisions(spaceId: String?, status: DecisionStatus?): Flow<List<DecisionRecord>> =
        decisionDao.observeDecisions(spaceId, status?.name).map { list -> list.map { it.toDomain() } }

    override fun observeDecision(decisionId: ChronicleId): Flow<DecisionRecord?> =
        decisionDao.observeById(decisionId.value).map { it?.toDomain() }

    override fun observeReviewsForDecision(decisionId: ChronicleId): Flow<List<DecisionReview>> =
        decisionDao.observeReviewsForDecision(decisionId.value).map { list -> list.map { it.toDomain() } }

    override fun observeScheduledReviews(): Flow<List<DecisionReview>> =
        decisionDao.observeScheduledReviews().map { list -> list.map { it.toDomain() } }

    override fun observeTagsForDecision(decisionId: ChronicleId): Flow<List<Tag>> =
        decisionDao.observeTagsForDecision(decisionId.value).map { tags ->
            tags.map { Tag(ChronicleId(it.id), it.name, Instant.ofEpochMilli(it.createdAtUtc)) }
        }

    override suspend fun getDecision(decisionId: ChronicleId): DecisionRecord? =
        decisionDao.getById(decisionId.value)?.toDomain()

    override suspend fun createDecision(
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
    ): RepoResult<DecisionRecord> {
        val cleanTitle = title.trim()
        val cleanOption = chosenOption.trim()
        val cleanRationale = rationale.trim()
        if (cleanTitle.isEmpty() || cleanOption.isEmpty() || cleanRationale.isEmpty()) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("Decision title, chosen option, and original reasoning are required."),
            )
        }
        return try {
            val saved = database.withTransaction {
                val now = clockProvider.nowInstant().toEpochMilli()
                val id = ChronicleId.random().value
                val entity = DecisionEntity(
                    id = id,
                    entryId = entryId?.value,
                    title = cleanTitle,
                    decisionDate = decisionDate.toString(),
                    contextStatement = contextStatement.trim(),
                    alternativesJson = json.encodeToString(alternatives.map { it.trim() }.filter { it.isNotEmpty() }),
                    chosenOption = cleanOption,
                    rationale = cleanRationale,
                    assumptions = assumptions?.trim()?.takeIf { it.isNotEmpty() },
                    expectedOutcome = expectedOutcome?.trim()?.takeIf { it.isNotEmpty() },
                    risks = risks?.trim()?.takeIf { it.isNotEmpty() },
                    confidenceLevel = confidenceLevel,
                    status = status.name,
                    categoryId = categoryId?.value,
                    spaceId = spaceId.ifBlank { "personal" },
                    createdAtUtc = now,
                    updatedAtUtc = now,
                )
                decisionDao.upsert(entity)
                tagIds.forEach { tagId -> decisionDao.addTagRef(DecisionTagCrossRef(id, tagId.value)) }
                entity.toDomain()
            }
            RepoResult.Success(saved)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun updateDecisionStatus(decisionId: ChronicleId, status: DecisionStatus): RepoResult<Unit> = try {
        val existing = decisionDao.getById(decisionId.value)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Decision not found."))
        decisionDao.upsert(existing.copy(status = status.name, updatedAtUtc = clockProvider.nowInstant().toEpochMilli()))
        RepoResult.Success(Unit)
    } catch (_: Throwable) {
        RepoResult.Failure(ChronicleError.DatabaseFailure())
    }

    override suspend fun scheduleReview(decisionId: ChronicleId, scheduledDate: LocalDate): RepoResult<DecisionReview> {
        return try {
            val now = clockProvider.nowInstant().toEpochMilli()
            val reviewId = ChronicleId.random()
            val entity = DecisionReviewEntity(
                id = reviewId.value,
                decisionId = decisionId.value,
                scheduledDate = scheduledDate.toString(),
                completedDate = null,
                status = DecisionReviewStatus.SCHEDULED.name,
                observedOutcome = null,
                outcomeComparison = null,
                assumptionsOutcome = null,
                lessonsLearned = null,
                decisionRemainsAppropriate = null,
                followUpAction = null,
                sourceEntryIdsJson = "[]",
                createdAtUtc = now,
                updatedAtUtc = now,
            )
            decisionDao.upsertReview(entity)
            reminderScheduler?.scheduleOrUpdate(ReminderKind.DECISION_REVIEW, reviewId, scheduledDate)
            RepoResult.Success(entity.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun rescheduleReview(reviewId: ChronicleId, newDate: LocalDate): RepoResult<DecisionReview> {
        return try {
            val existing = decisionDao.getReviewById(reviewId.value)
                ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Review not found."))
            if (existing.status == DecisionReviewStatus.COMPLETED.name) {
                return RepoResult.Failure(ChronicleError.ValidationFailure("Completed reviews cannot be overwritten; schedule a new review instead."))
            }
            val updated = existing.copy(
                scheduledDate = newDate.toString(),
                status = DecisionReviewStatus.SCHEDULED.name,
                updatedAtUtc = clockProvider.nowInstant().toEpochMilli(),
            )
            decisionDao.upsertReview(updated)
            reminderScheduler?.scheduleOrUpdate(ReminderKind.DECISION_REVIEW, reviewId, newDate)
            RepoResult.Success(updated.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun cancelReview(reviewId: ChronicleId): RepoResult<Unit> = try {
        val existing = decisionDao.getReviewById(reviewId.value)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Review not found."))
        if (existing.status == DecisionReviewStatus.COMPLETED.name) {
            return RepoResult.Failure(ChronicleError.ValidationFailure("Completed reviews cannot be cancelled."))
        }
        decisionDao.upsertReview(
            existing.copy(
                status = DecisionReviewStatus.CANCELLED.name,
                updatedAtUtc = clockProvider.nowInstant().toEpochMilli(),
            ),
        )
        reminderScheduler?.cancelForTarget(reviewId)
        RepoResult.Success(Unit)
    } catch (_: Throwable) {
        RepoResult.Failure(ChronicleError.DatabaseFailure())
    }

    override suspend fun completeReview(
        reviewId: ChronicleId,
        observedOutcome: String,
        outcomeComparison: String?,
        assumptionsOutcome: String?,
        lessonsLearned: String?,
        decisionRemainsAppropriate: Boolean?,
        followUpAction: String?,
        sourceEntryIds: List<ChronicleId>,
    ): RepoResult<DecisionReview> {
        val cleanOutcome = observedOutcome.trim()
        if (cleanOutcome.isEmpty()) {
            return RepoResult.Failure(ChronicleError.ValidationFailure("Observed outcome is required."))
        }
        return try {
            val existing = decisionDao.getReviewById(reviewId.value)
                ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Review not found."))
            val now = clockProvider.nowInstant().toEpochMilli()
            val updated = existing.copy(
                completedDate = clockProvider.todayLocalDate().toString(),
                status = DecisionReviewStatus.COMPLETED.name,
                observedOutcome = cleanOutcome,
                outcomeComparison = outcomeComparison?.trim()?.takeIf { it.isNotEmpty() },
                assumptionsOutcome = assumptionsOutcome?.trim()?.takeIf { it.isNotEmpty() },
                lessonsLearned = lessonsLearned?.trim()?.takeIf { it.isNotEmpty() },
                decisionRemainsAppropriate = decisionRemainsAppropriate,
                followUpAction = followUpAction?.trim()?.takeIf { it.isNotEmpty() },
                sourceEntryIdsJson = json.encodeToString(sourceEntryIds.map { it.value }),
                updatedAtUtc = now,
            )
            decisionDao.upsertReview(updated)
            reminderScheduler?.cancelForTarget(reviewId)
            RepoResult.Success(updated.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun deleteDecision(decisionId: ChronicleId): RepoResult<Unit> = try {
        val reviews = decisionDao.getAllReviews().filter { it.decisionId == decisionId.value }
        reviews.forEach { reminderScheduler?.cancelForTarget(ChronicleId(it.id)) }
        decisionDao.deleteById(decisionId.value)
        RepoResult.Success(Unit)
    } catch (_: Throwable) {
        RepoResult.Failure(ChronicleError.DatabaseFailure())
    }

    private fun DecisionEntity.toDomain(): DecisionRecord = DecisionRecord(
        id = ChronicleId(id),
        entryId = entryId?.let(::ChronicleId),
        title = title,
        decisionDate = LocalDate.parse(decisionDate),
        contextStatement = contextStatement,
        alternatives = runCatching { json.decodeFromString<List<String>>(alternativesJson) }.getOrDefault(emptyList()),
        chosenOption = chosenOption,
        rationale = rationale,
        assumptions = assumptions,
        expectedOutcome = expectedOutcome,
        risks = risks,
        confidenceLevel = confidenceLevel,
        status = DecisionStatus.fromRaw(status),
        categoryId = categoryId?.let(::ChronicleId),
        spaceId = spaceId,
        createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
        updatedAtUtc = Instant.ofEpochMilli(updatedAtUtc),
    )

    private fun DecisionReviewEntity.toDomain(): DecisionReview = DecisionReview(
        id = ChronicleId(id),
        decisionId = ChronicleId(decisionId),
        scheduledDate = LocalDate.parse(scheduledDate),
        completedDate = completedDate?.let(LocalDate::parse),
        status = DecisionReviewStatus.fromRaw(status),
        observedOutcome = observedOutcome,
        outcomeComparison = outcomeComparison,
        assumptionsOutcome = assumptionsOutcome,
        lessonsLearned = lessonsLearned,
        decisionRemainsAppropriate = decisionRemainsAppropriate,
        followUpAction = followUpAction,
        sourceEntryIds = runCatching { json.decodeFromString<List<String>>(sourceEntryIdsJson).map(::ChronicleId) }.getOrDefault(emptyList()),
        createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
        updatedAtUtc = Instant.ofEpochMilli(updatedAtUtc),
    )
}

class RoomFutureLetterRepository(
    private val futureLetterDao: FutureLetterDao,
    private val reminderScheduler: LocalReminderScheduler?,
    private val clockProvider: ClockProvider,
) : FutureLetterRepository {

    override fun observeLetters(spaceId: String?): Flow<List<FutureLetter>> =
        futureLetterDao.observeLetters(spaceId).map { list -> list.map { it.toDomain() } }

    override fun observeLetter(letterId: ChronicleId): Flow<FutureLetter?> =
        futureLetterDao.observeById(letterId.value).map { it?.toDomain() }

    override suspend fun getLetterByEntryId(entryId: ChronicleId): FutureLetter? =
        futureLetterDao.getByEntryId(entryId.value)?.toDomain()

    override suspend fun reconcileAvailability(today: LocalDate): Int {
        val due = futureLetterDao.getSealedLettersDueBy(today.toString())
        val now = clockProvider.nowInstant().toEpochMilli()
        for (letter in due) {
            futureLetterDao.upsert(
                letter.copy(status = FutureLetterStatus.AVAILABLE.name, updatedAtUtc = now),
            )
        }
        return due.size
    }

    override suspend fun sealOrUpdateLetter(
        entryId: ChronicleId,
        titleSnapshot: String?,
        writtenDate: LocalDate,
        revealDate: LocalDate,
        spaceId: String,
        sealNow: Boolean,
    ): RepoResult<FutureLetter> {
        val today = clockProvider.todayLocalDate()
        if (sealNow && !revealDate.isAfter(today)) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("Reveal date must be in the future when sealing a letter."),
            )
        }
        return try {
            val now = clockProvider.nowInstant().toEpochMilli()
            val existing = futureLetterDao.getByEntryId(entryId.value)
            val id = existing?.id ?: ChronicleId.random().value
            val status = if (sealNow) FutureLetterStatus.SEALED else FutureLetterStatus.DRAFT
            val entity = FutureLetterEntity(
                id = id,
                entryId = entryId.value,
                titleSnapshot = titleSnapshot?.trim()?.takeIf { it.isNotEmpty() },
                writtenDate = writtenDate.toString(),
                revealDate = revealDate.toString(),
                spaceId = spaceId.ifBlank { "personal" },
                status = status.name,
                openedAtUtc = existing?.openedAtUtc,
                openedEarly = existing?.openedEarly ?: false,
                followUpNote = existing?.followUpNote,
                createdAtUtc = existing?.createdAtUtc ?: now,
                updatedAtUtc = now,
            )
            futureLetterDao.upsert(entity)
            if (status == FutureLetterStatus.SEALED) {
                reminderScheduler?.scheduleOrUpdate(ReminderKind.FUTURE_LETTER, ChronicleId(id), revealDate)
            } else {
                reminderScheduler?.cancelForTarget(ChronicleId(id))
            }
            RepoResult.Success(entity.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun openLetter(
        letterId: ChronicleId,
        today: LocalDate,
        allowEarlyOpen: Boolean,
    ): RepoResult<FutureLetter> {
        return try {
            val existing = futureLetterDao.getById(letterId.value)
                ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Future letter not found."))
            val revealDate = LocalDate.parse(existing.revealDate)
            val isBeforeReveal = today.isBefore(revealDate)
            if (isBeforeReveal && !allowEarlyOpen) {
                return RepoResult.Failure(
                    ChronicleError.ValidationFailure("This letter is sealed until $revealDate."),
                )
            }
            val now = clockProvider.nowInstant().toEpochMilli()
            val updated = existing.copy(
                status = FutureLetterStatus.OPENED.name,
                openedAtUtc = existing.openedAtUtc ?: now,
                openedEarly = existing.openedEarly || isBeforeReveal,
                updatedAtUtc = now,
            )
            futureLetterDao.upsert(updated)
            reminderScheduler?.cancelForTarget(letterId)
            RepoResult.Success(updated.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun saveFollowUpNote(letterId: ChronicleId, note: String?): RepoResult<Unit> = try {
        val existing = futureLetterDao.getById(letterId.value)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Future letter not found."))
        futureLetterDao.upsert(
            existing.copy(
                followUpNote = note?.trim()?.takeIf { it.isNotEmpty() },
                updatedAtUtc = clockProvider.nowInstant().toEpochMilli(),
            ),
        )
        RepoResult.Success(Unit)
    } catch (_: Throwable) {
        RepoResult.Failure(ChronicleError.DatabaseFailure())
    }

    override suspend fun deleteLetter(letterId: ChronicleId): RepoResult<Unit> = try {
        reminderScheduler?.cancelForTarget(letterId)
        futureLetterDao.deleteById(letterId.value)
        RepoResult.Success(Unit)
    } catch (_: Throwable) {
        RepoResult.Failure(ChronicleError.DatabaseFailure())
    }

    private fun FutureLetterEntity.toDomain(): FutureLetter = FutureLetter(
        id = ChronicleId(id),
        entryId = ChronicleId(entryId),
        titleSnapshot = titleSnapshot,
        writtenDate = LocalDate.parse(writtenDate),
        revealDate = LocalDate.parse(revealDate),
        spaceId = spaceId,
        status = FutureLetterStatus.fromRaw(status),
        openedAtUtc = openedAtUtc?.let(Instant::ofEpochMilli),
        openedEarly = openedEarly,
        followUpNote = followUpNote,
        createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
        updatedAtUtc = Instant.ofEpochMilli(updatedAtUtc),
    )
}
