package com.chronicle.journal.data.repository

import androidx.room.withTransaction
import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.common.ResourceLimits
import com.chronicle.journal.core.common.RevisionRetentionCandidate
import com.chronicle.journal.core.common.RevisionRetentionPolicy
import com.chronicle.journal.core.database.AttachmentEntity
import com.chronicle.journal.core.database.ChronicleDatabase
import com.chronicle.journal.core.database.DeletedEntryMarkerDao
import com.chronicle.journal.core.database.DeletedEntryMarkerEntity
import com.chronicle.journal.core.database.EntryAttachmentCrossRef
import com.chronicle.journal.core.database.EntryLocationEntity
import com.chronicle.journal.core.database.EntryRevisionDao
import com.chronicle.journal.core.database.EntryRevisionEntity
import com.chronicle.journal.core.database.JournalDraftDao
import com.chronicle.journal.core.database.JournalDraftEntity
import com.chronicle.journal.core.database.JournalEntryDao
import com.chronicle.journal.core.database.JournalEntryEntity
import com.chronicle.journal.core.database.RevisionAttachmentRefEntity
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.core.work.LocalReminderScheduler
import com.chronicle.journal.domain.model.EntryRevision
import com.chronicle.journal.domain.model.EntryStatus
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.JournalDraft
import com.chronicle.journal.domain.model.JournalEntry
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveDraftRequest
import com.chronicle.journal.domain.repository.SaveEntryRequest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RoomJournalRepository(
    private val database: ChronicleDatabase,
    private val entryDao: JournalEntryDao,
    private val draftDao: JournalDraftDao,
    private val revisionDao: EntryRevisionDao,
    private val deletedMarkerDao: DeletedEntryMarkerDao,
    private val clockProvider: ClockProvider,
    private val mediaStore: ManagedMediaStore? = null,
    private val reminderScheduler: LocalReminderScheduler? = null,
    private val revisionRetentionPolicy: RevisionRetentionPolicy = RevisionRetentionPolicy(),
) : JournalRepository {

    override fun observeRecentPublished(limit: Int, spaceId: String?): Flow<List<JournalEntry>> =
        entryDao.observeRecentPublished(limit, spaceId).map { list -> list.map { it.toDomain() } }

    override fun observeAllPublished(spaceId: String?): Flow<List<JournalEntry>> =
        entryDao.observeAllPublished(spaceId).map { list -> list.map { it.toDomain() } }

    override fun observeByChapter(chapterId: ChronicleId): Flow<List<JournalEntry>> =
        entryDao.observeByChapter(chapterId.value).map { list -> list.map { it.toDomain() } }

    override fun observeByCollection(collectionId: ChronicleId): Flow<List<JournalEntry>> =
        entryDao.observeByCollection(collectionId.value).map { list -> list.map { it.toDomain() } }

    override fun observeArchived(): Flow<List<JournalEntry>> =
        entryDao.observeArchived().map { list -> list.map { it.toDomain() } }

    override fun observeTrashed(): Flow<List<JournalEntry>> =
        entryDao.observeTrashed().map { list -> list.map { it.toDomain() } }

    override fun observeFavorites(): Flow<List<JournalEntry>> =
        entryDao.observeFavorites().map { list -> list.map { it.toDomain() } }

    override fun observeBookmarks(): Flow<List<JournalEntry>> =
        entryDao.observeBookmarks().map { list -> list.map { it.toDomain() } }

    override fun observeByCategory(categoryId: ChronicleId): Flow<List<JournalEntry>> =
        entryDao.observeByCategory(categoryId.value).map { list -> list.map { it.toDomain() } }

    override fun observeByTag(tagId: ChronicleId): Flow<List<JournalEntry>> =
        entryDao.observeByTag(tagId.value).map { list -> list.map { it.toDomain() } }

    override fun observeEntry(id: ChronicleId): Flow<JournalEntry?> =
        entryDao.observeById(id.value).map { it?.toDomain() }

    override suspend fun getEntry(id: ChronicleId): JournalEntry? =
        entryDao.getById(id.value)?.toDomain()

    override suspend fun saveAndPublishEntry(request: SaveEntryRequest): RepoResult<JournalEntry> {
        val cleanTitle = request.title?.trim()?.takeIf { it.isNotEmpty() }
        val hasDraftAttachments = request.activeDraftId?.let {
            database.entryAttachmentDao().getRawDraftRefs(it.value).isNotEmpty()
        } ?: false
        if (cleanTitle == null && request.markdownBody.isBlank() && !hasDraftAttachments) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("Write a title, journal note, or attach media before saving."),
            )
        }
        val bodyBytes = request.markdownBody.encodeToByteArray().size.toLong()
        if (bodyBytes > ResourceLimits.MAX_ENTRY_BODY_BYTES) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure(
                    "Entry exceeds the ${ResourceLimits.MAX_ENTRY_BODY_BYTES / ResourceLimits.MIB} MiB text limit.",
                ),
            )
        }

        return try {
            database.withTransaction {
                val now = clockProvider.nowInstant().toEpochMilli()
                val existing = request.existingEntryId?.let { entryDao.getById(it.value) }
                if (existing != null && existing.status == EntryStatus.TRASHED.name) {
                    return@withTransaction RepoResult.Failure(
                        ChronicleError.ValidationFailure("Cannot edit a trashed entry. Restore it first."),
                    )
                }
                if (existing != null && request.expectedVersion != null && existing.version != request.expectedVersion) {
                    return@withTransaction RepoResult.Failure(
                        ChronicleError.ValidationFailure("A newer version of this entry was already saved."),
                    )
                }

                val entryId = existing?.id ?: (request.existingEntryId ?: ChronicleId.random()).value
                val draftRefs = request.activeDraftId?.let {
                    database.entryAttachmentDao().getRawDraftRefs(it.value)
                }
                val existingEntryRefs = if (existing != null) {
                    database.entryAttachmentDao().getRawEntryRefs(entryId)
                } else emptyList()
                val attachmentsChanged = draftRefs != null && (
                    draftRefs.size != existingEntryRefs.size ||
                        draftRefs.zip(existingEntryRefs).any { (d, e) ->
                            d.attachmentId != e.attachmentId ||
                                d.sortOrder != e.sortOrder ||
                                d.caption != e.caption ||
                                d.displayLabel != e.displayLabel
                        }
                    )
                val meaningfulChange = existing == null ||
                    hasMeaningfulChange(existing, cleanTitle, request) ||
                    attachmentsChanged

                val latestRev = if (meaningfulChange) revisionDao.getLatestForEntry(entryId) else null
                val newRevisionId = if (meaningfulChange) ChronicleId.random().value else existing?.currentRevisionId

                // Preserve ARCHIVED status if editing an archived entry
                val nextStatus = if (existing?.status == EntryStatus.ARCHIVED.name) {
                    EntryStatus.ARCHIVED.name
                } else {
                    EntryStatus.PUBLISHED.name
                }

                val entity = JournalEntryEntity(
                    id = entryId,
                    title = cleanTitle,
                    markdownBody = request.markdownBody,
                    entryType = request.entryType.stableId,
                    spaceId = request.spaceId.ifBlank { JournalEntryEntity.DEFAULT_PERSONAL_SPACE_ID },
                    occurredDate = request.occurredDate.toString(),
                    occurredTime = request.occurredTime?.toString(),
                    occurredZoneId = request.occurredZoneId.id,
                    createdAtUtc = existing?.createdAtUtc ?: now,
                    updatedAtUtc = if (meaningfulChange) now else (existing?.updatedAtUtc ?: now),
                    publishedAtUtc = existing?.publishedAtUtc ?: now,
                    status = nextStatus,
                    templateId = request.templateId?.value ?: existing?.templateId,
                    templateVersion = request.templateVersion ?: existing?.templateVersion,
                    version = if (meaningfulChange) (existing?.version ?: 0L) + 1L else (existing?.version ?: 1L),
                    currentRevisionId = newRevisionId,
                    isFavorite = existing?.isFavorite ?: false,
                    isBookmarked = existing?.isBookmarked ?: false,
                    categoryId = existing?.categoryId,
                    archivedAtUtc = existing?.archivedAtUtc,
                    deletedAtUtc = null,
                    preTrashStatus = null,
                    isLocked = existing?.isLocked ?: false,
                )
                entryDao.upsert(entity)

                if (draftRefs != null) {
                    database.entryAttachmentDao().deleteAllEntryRefs(entryId)
                    if (draftRefs.isNotEmpty()) {
                        database.entryAttachmentDao().insertAllEntryRefs(
                            draftRefs.map { ref ->
                                EntryAttachmentCrossRef(
                                    entryId = entryId,
                                    attachmentId = ref.attachmentId,
                                    sortOrder = ref.sortOrder,
                                    caption = ref.caption,
                                    displayLabel = ref.displayLabel,
                                    createdAtUtc = ref.createdAtUtc,
                                )
                            },
                        )
                    }
                    val draftLoc = database.locationDao().getForDraft(request.activeDraftId.value)
                    if (draftLoc != null) {
                        database.locationDao().upsertEntryLocation(
                            EntryLocationEntity(
                                entryId = entryId,
                                latitude = draftLoc.latitude,
                                longitude = draftLoc.longitude,
                                accuracyMeters = draftLoc.accuracyMeters,
                                placeName = draftLoc.placeName,
                                source = draftLoc.source,
                                capturedAtUtc = draftLoc.capturedAtUtc,
                            ),
                        )
                    } else if (existing != null) {
                        database.locationDao().deleteEntryLocation(entryId)
                    }
                }

                if (meaningfulChange && newRevisionId != null) {
                    val nextNum = (latestRev?.revisionNumber ?: 0) + 1
                    revisionDao.insert(
                        EntryRevisionEntity(
                            id = newRevisionId,
                            entryId = entryId,
                            parentRevisionId = latestRev?.id,
                            revisionNumber = nextNum,
                            titleSnapshot = cleanTitle,
                            markdownSnapshot = request.markdownBody,
                            entryTypeSnapshot = request.entryType.stableId,
                            occurredDateSnapshot = request.occurredDate.toString(),
                            occurredTimeSnapshot = request.occurredTime?.toString(),
                            occurredZoneIdSnapshot = request.occurredZoneId.id,
                            isOriginalPublished = existing == null && nextNum == 1,
                            isMigratedBaseline = false,
                            isPinned = false,
                            hasExternalReference = false,
                            createdAtUtc = now,
                        ),
                    )
                    val currentEntryRefs = database.entryAttachmentDao().getRawEntryRefs(entryId)
                    if (currentEntryRefs.isNotEmpty()) {
                        database.entryAttachmentDao().insertAllRevisionRefs(
                            currentEntryRefs.map { ref ->
                                RevisionAttachmentRefEntity(
                                    revisionId = newRevisionId,
                                    attachmentId = ref.attachmentId,
                                    sortOrder = ref.sortOrder,
                                    caption = ref.caption,
                                    displayLabel = ref.displayLabel,
                                )
                            },
                        )
                    }
                    pruneEligibleRevisions(entryId)
                }

                request.activeDraftId?.let { draftDao.deleteById(it.value) }
                draftDao.deleteByEntryId(entity.id)
                RepoResult.Success(entity.toDomain())
            }.also { cleanupOrphanedAttachments() }
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun moveEntryToSpace(entryId: ChronicleId, spaceId: String): RepoResult<Unit> {
        return try {
            entryDao.updateSpace(entryId.value, spaceId.ifBlank { JournalEntryEntity.DEFAULT_PERSONAL_SPACE_ID })
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override fun observeRevisions(entryId: ChronicleId): Flow<List<EntryRevision>> =
        revisionDao.observeForEntry(entryId.value).map { list -> list.map { it.toDomain() } }

    override suspend fun setRevisionPinned(revisionId: ChronicleId, isPinned: Boolean): RepoResult<Unit> {
        return try {
            revisionDao.updatePinned(revisionId.value, isPinned)
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun restoreRevision(
        entryId: ChronicleId,
        revisionId: ChronicleId,
        discardPendingDraft: Boolean,
    ): RepoResult<JournalEntry> {
        return try {
            database.withTransaction {
                val entry = entryDao.getById(entryId.value)
                    ?: return@withTransaction RepoResult.Failure(
                        ChronicleError.ValidationFailure("Journal entry not found."),
                    )
                if (entry.status == EntryStatus.TRASHED.name) {
                    return@withTransaction RepoResult.Failure(
                        ChronicleError.ValidationFailure("Restore this entry from Trash before restoring a revision."),
                    )
                }
                val pendingDraft = draftDao.getByEntryId(entryId.value)
                if (pendingDraft != null && !discardPendingDraft) {
                    return@withTransaction RepoResult.Failure(
                        ChronicleError.ValidationFailure(
                            "An unpublished edit draft exists for this entry. Confirm discarding the draft to restore this revision.",
                        ),
                    )
                }
                val targetRevision = revisionDao.getById(revisionId.value)
                    ?: return@withTransaction RepoResult.Failure(
                        ChronicleError.ValidationFailure("Selected revision was not found."),
                    )
                if (targetRevision.entryId != entryId.value) {
                    return@withTransaction RepoResult.Failure(
                        ChronicleError.ValidationFailure("Revision does not belong to this entry."),
                    )
                }

                val now = clockProvider.nowInstant().toEpochMilli()
                val latestRev = revisionDao.getLatestForEntry(entryId.value)
                val nextNum = (latestRev?.revisionNumber ?: 0) + 1
                val restoredRevId = ChronicleId.random().value

                revisionDao.insert(
                    EntryRevisionEntity(
                        id = restoredRevId,
                        entryId = entryId.value,
                        parentRevisionId = latestRev?.id,
                        revisionNumber = nextNum,
                        titleSnapshot = targetRevision.titleSnapshot,
                        markdownSnapshot = targetRevision.markdownSnapshot,
                        entryTypeSnapshot = targetRevision.entryTypeSnapshot,
                        occurredDateSnapshot = targetRevision.occurredDateSnapshot,
                        occurredTimeSnapshot = targetRevision.occurredTimeSnapshot,
                        occurredZoneIdSnapshot = targetRevision.occurredZoneIdSnapshot,
                        isOriginalPublished = false,
                        isMigratedBaseline = false,
                        isPinned = false,
                        hasExternalReference = false,
                        createdAtUtc = now,
                    ),
                )
                pruneEligibleRevisions(entryId.value)

                val updatedEntry = entry.copy(
                    title = targetRevision.titleSnapshot,
                    markdownBody = targetRevision.markdownSnapshot,
                    entryType = targetRevision.entryTypeSnapshot,
                    occurredDate = targetRevision.occurredDateSnapshot,
                    occurredTime = targetRevision.occurredTimeSnapshot,
                    occurredZoneId = targetRevision.occurredZoneIdSnapshot,
                    updatedAtUtc = now,
                    currentRevisionId = restoredRevId,
                    version = entry.version + 1L,
                )
                entryDao.upsert(updatedEntry)
                val targetAttRefs = database.entryAttachmentDao().getRawRevisionRefs(revisionId.value)
                database.entryAttachmentDao().deleteAllEntryRefs(entryId.value)
                if (targetAttRefs.isNotEmpty()) {
                    database.entryAttachmentDao().insertAllEntryRefs(
                        targetAttRefs.map { ref ->
                            EntryAttachmentCrossRef(
                                entryId = entryId.value,
                                attachmentId = ref.attachmentId,
                                sortOrder = ref.sortOrder,
                                caption = ref.caption,
                                displayLabel = ref.displayLabel,
                                createdAtUtc = now,
                            )
                        },
                    )
                    database.entryAttachmentDao().insertAllRevisionRefs(
                        targetAttRefs.map { ref ->
                            ref.copy(revisionId = restoredRevId)
                        },
                    )
                }
                if (discardPendingDraft) {
                    draftDao.deleteByEntryId(entryId.value)
                }
                RepoResult.Success(updatedEntry.toDomain())
            }.also { cleanupOrphanedAttachments() }
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun setFavorite(entryId: ChronicleId, isFavorite: Boolean): RepoResult<Unit> {
        return try {
            entryDao.updateFavorite(entryId.value, isFavorite)
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun setBookmark(entryId: ChronicleId, isBookmarked: Boolean): RepoResult<Unit> {
        return try {
            entryDao.updateBookmark(entryId.value, isBookmarked)
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun archiveEntry(entryId: ChronicleId): RepoResult<Unit> {
        return try {
            database.withTransaction {
                val entry = entryDao.getById(entryId.value)
                    ?: return@withTransaction RepoResult.Failure(ChronicleError.ValidationFailure("Entry not found."))
                if (entry.status == EntryStatus.TRASHED.name) {
                    return@withTransaction RepoResult.Failure(
                        ChronicleError.ValidationFailure("Restore entry from Trash before archiving."),
                    )
                }
                val now = clockProvider.nowInstant().toEpochMilli()
                entryDao.upsert(
                    entry.copy(
                        status = EntryStatus.ARCHIVED.name,
                        archivedAtUtc = now,
                    ),
                )
                RepoResult.Success(Unit)
            }
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun unarchiveEntry(entryId: ChronicleId): RepoResult<Unit> {
        return try {
            database.withTransaction {
                val entry = entryDao.getById(entryId.value)
                    ?: return@withTransaction RepoResult.Failure(ChronicleError.ValidationFailure("Entry not found."))
                if (entry.status != EntryStatus.ARCHIVED.name) {
                    return@withTransaction RepoResult.Success(Unit)
                }
                entryDao.upsert(
                    entry.copy(
                        status = EntryStatus.PUBLISHED.name,
                        archivedAtUtc = null,
                    ),
                )
                RepoResult.Success(Unit)
            }
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun moveToTrash(entryId: ChronicleId): RepoResult<Unit> {
        return try {
            database.withTransaction {
                val entry = entryDao.getById(entryId.value)
                    ?: return@withTransaction RepoResult.Failure(ChronicleError.ValidationFailure("Entry not found."))
                if (entry.status == EntryStatus.TRASHED.name) {
                    return@withTransaction RepoResult.Success(Unit)
                }
                val now = clockProvider.nowInstant().toEpochMilli()
                draftDao.deleteByEntryId(entryId.value)
                entryDao.upsert(
                    entry.copy(
                        status = EntryStatus.TRASHED.name,
                        preTrashStatus = entry.status,
                        deletedAtUtc = now,
                    ),
                )
                RepoResult.Success(Unit)
            }.also {
                if (it is RepoResult.Success) {
                    cancelRemindersForEntry(entryId.value)
                }
            }
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun restoreFromTrash(entryId: ChronicleId): RepoResult<Unit> {
        return try {
            database.withTransaction {
                val entry = entryDao.getById(entryId.value)
                    ?: return@withTransaction RepoResult.Failure(ChronicleError.ValidationFailure("Entry not found."))
                if (entry.status != EntryStatus.TRASHED.name) {
                    return@withTransaction RepoResult.Success(Unit)
                }
                val restoredStatus = when (entry.preTrashStatus) {
                    EntryStatus.ARCHIVED.name -> EntryStatus.ARCHIVED.name
                    else -> EntryStatus.PUBLISHED.name
                }
                val validCategoryId = entry.categoryId?.let { catId ->
                    database.categoryDao().getById(catId)?.id
                }
                entryDao.upsert(
                    entry.copy(
                        status = restoredStatus,
                        deletedAtUtc = null,
                        preTrashStatus = null,
                        categoryId = validCategoryId,
                    ),
                )
                RepoResult.Success(Unit)
            }.also {
                if (it is RepoResult.Success) {
                    reminderScheduler?.reconcileAll()
                }
            }
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun permanentlyDeleteEntry(entryId: ChronicleId): RepoResult<Unit> {
        return try {
            cancelRemindersForEntry(entryId.value)
            database.withTransaction {
                val now = clockProvider.nowInstant().toEpochMilli()
                draftDao.deleteByEntryId(entryId.value)
                entryDao.deleteById(entryId.value)
                deletedMarkerDao.upsert(DeletedEntryMarkerEntity(entryId = entryId.value, deletedAtUtc = now))
                entryDao.rebuildFtsIndex()
            }
            cleanupOrphanedAttachments()
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun emptyTrash(): RepoResult<Int> {
        return try {
            database.withTransaction {
                val now = clockProvider.nowInstant().toEpochMilli()
                val trashedIds = entryDao.getAllTrashedIds()
                for (id in trashedIds) {
                    draftDao.deleteByEntryId(id)
                    entryDao.deleteById(id)
                    deletedMarkerDao.upsert(DeletedEntryMarkerEntity(entryId = id, deletedAtUtc = now))
                }
                if (trashedIds.isNotEmpty()) {
                    entryDao.rebuildFtsIndex()
                }
                RepoResult.Success(trashedIds.size)
            }
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun countEntriesExpiringUnder(retentionDays: Int): Int {
        val cutoff = clockProvider.nowInstant().minus(retentionDays.toLong(), ChronoUnit.DAYS).toEpochMilli()
        return entryDao.countTrashedBefore(cutoff)
    }

    override suspend fun purgeExpiredTrash(retentionDays: Int): RepoResult<Int> {
        if (retentionDays <= 0) return RepoResult.Success(0)
        return try {
            database.withTransaction {
                val now = clockProvider.nowInstant()
                val cutoff = now.minus(retentionDays.toLong(), ChronoUnit.DAYS).toEpochMilli()
                val expiredIds = entryDao.getExpiredTrashedIds(cutoff)
                var purgedCount = 0
                for (id in expiredIds) {
                    val current = entryDao.getById(id)
                    // Revalidate inside transaction so concurrently recovered entries are never purged
                    if (current != null &&
                        current.status == EntryStatus.TRASHED.name &&
                        current.deletedAtUtc != null &&
                        current.deletedAtUtc <= cutoff
                    ) {
                        draftDao.deleteByEntryId(id)
                        entryDao.deleteById(id)
                        deletedMarkerDao.upsert(
                            DeletedEntryMarkerEntity(entryId = id, deletedAtUtc = now.toEpochMilli()),
                        )
                        purgedCount++
                    }
                }
                if (purgedCount > 0) {
                    entryDao.rebuildFtsIndex()
                }
                RepoResult.Success(purgedCount)
            }
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override fun observeDrafts(): Flow<List<JournalDraft>> =
        draftDao.observeAllDrafts().map { list -> list.map { it.toDomain() } }

    override suspend fun getDraft(id: ChronicleId): JournalDraft? =
        draftDao.getById(id.value)?.toDomain()

    override suspend fun getDraftForEntry(entryId: ChronicleId): JournalDraft? =
        draftDao.getByEntryId(entryId.value)?.toDomain()

    override suspend fun saveDraft(request: SaveDraftRequest): RepoResult<JournalDraft> {
        val cleanTitle = request.title?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanTitle == null && request.markdownBody.isBlank()) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("Empty draft was not persisted."),
            )
        }
        val bodyBytes = request.markdownBody.encodeToByteArray().size.toLong()
        if (bodyBytes > ResourceLimits.MAX_ENTRY_BODY_BYTES) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("Draft exceeds maximum entry size."),
            )
        }

        return try {
            val parentEntry = request.entryId?.let { entryDao.getById(it.value) }
            if (parentEntry?.status == EntryStatus.TRASHED.name) {
                return RepoResult.Failure(
                    ChronicleError.ValidationFailure("Cannot save draft for a trashed entry."),
                )
            }
            val now = clockProvider.nowInstant().toEpochMilli()
            val entity = JournalDraftEntity(
                id = request.draftId.value,
                entryId = request.entryId?.value,
                title = cleanTitle,
                markdownBody = request.markdownBody,
                entryType = request.entryType.stableId,
                spaceId = request.spaceId.ifBlank { JournalEntryEntity.DEFAULT_PERSONAL_SPACE_ID },
                occurredDate = request.occurredDate.toString(),
                occurredTime = request.occurredTime?.toString(),
                occurredZoneId = request.occurredZoneId.id,
                templateId = request.templateId?.value,
                templateVersion = request.templateVersion,
                updatedAtUtc = now,
            )
            draftDao.upsert(entity)
            RepoResult.Success(entity.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun discardDraft(draftId: ChronicleId): RepoResult<Unit> {
        return try {
            draftDao.deleteById(draftId.value)
            cleanupOrphanedAttachments()
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    private suspend fun cancelRemindersForEntry(entryId: String) {
        val letter = database.futureLetterDao().getByEntryId(entryId)
        if (letter != null) {
            reminderScheduler?.cancelForTarget(ChronicleId(letter.id))
        }
        val decision = database.decisionDao().getByEntryId(entryId)
        if (decision != null) {
            database.decisionDao().getAllReviews()
                .filter { it.decisionId == decision.id }
                .forEach { reminderScheduler?.cancelForTarget(ChronicleId(it.id)) }
        }
    }

    private suspend fun cleanupOrphanedAttachments() {
        val orphans: List<AttachmentEntity> = database.withTransaction {
            val unreferenced = database.attachmentDao().getUnreferencedAttachments()
            unreferenced.forEach { database.attachmentDao().deleteById(it.id) }
            unreferenced
        }
        orphans.forEach { att ->
            mediaStore?.deleteFiles(att.encryptedFileName, att.thumbnailFileName)
        }
    }

    private suspend fun pruneEligibleRevisions(entryId: String) {
        val allRevisions = revisionDao.getForEntry(entryId)
        val candidates = allRevisions.map { rev ->
            RevisionRetentionCandidate(
                revisionId = ChronicleId(rev.id),
                revisionNumber = rev.revisionNumber,
                isOriginalPublished = rev.isOriginalPublished || rev.isMigratedBaseline,
                isPinned = rev.isPinned,
                hasExternalReference = rev.hasExternalReference,
            )
        }
        val toPrune = revisionRetentionPolicy.selectPrunableRevisionIds(candidates)
        if (toPrune.isNotEmpty()) {
            revisionDao.deleteByIds(toPrune.map { it.value })
        }
    }

    private fun hasMeaningfulChange(
        existing: JournalEntryEntity,
        cleanTitle: String?,
        request: SaveEntryRequest,
    ): Boolean {
        return existing.title != cleanTitle ||
            existing.markdownBody != request.markdownBody ||
            existing.entryType != request.entryType.stableId ||
            existing.spaceId != request.spaceId ||
            existing.occurredDate != request.occurredDate.toString() ||
            existing.occurredTime != request.occurredTime?.toString() ||
            existing.occurredZoneId != request.occurredZoneId.id
    }
}

internal fun JournalEntryEntity.toDomain(): JournalEntry = JournalEntry(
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
    templateId = ChronicleId.parseOrNull(templateId),
    templateVersion = templateVersion,
    version = version,
    currentRevisionId = ChronicleId.parseOrNull(currentRevisionId),
    isFavorite = isFavorite,
    isBookmarked = isBookmarked,
    excludeFromMemories = excludeFromMemories,
    categoryId = ChronicleId.parseOrNull(categoryId),
    archivedAtUtc = archivedAtUtc?.let(Instant::ofEpochMilli),
    deletedAtUtc = deletedAtUtc?.let(Instant::ofEpochMilli),
    preTrashStatus = preTrashStatus?.let { runCatching { EntryStatus.valueOf(it) }.getOrNull() },
)

private fun EntryRevisionEntity.toDomain(): EntryRevision = EntryRevision(
    id = ChronicleId(id),
    entryId = ChronicleId(entryId),
    parentRevisionId = ChronicleId.parseOrNull(parentRevisionId),
    revisionNumber = revisionNumber,
    titleSnapshot = titleSnapshot,
    markdownSnapshot = markdownSnapshot,
    entryTypeSnapshot = EntryType.fromStableId(entryTypeSnapshot),
    occurredDateSnapshot = LocalDate.parse(occurredDateSnapshot),
    occurredTimeSnapshot = occurredTimeSnapshot?.let(LocalTime::parse),
    occurredZoneIdSnapshot = ZoneId.of(occurredZoneIdSnapshot),
    isOriginalPublished = isOriginalPublished,
    isMigratedBaseline = isMigratedBaseline,
    isPinned = isPinned,
    hasExternalReference = hasExternalReference,
    createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
)

private fun JournalDraftEntity.toDomain(): JournalDraft = JournalDraft(
    id = ChronicleId(id),
    entryId = ChronicleId.parseOrNull(entryId),
    title = title,
    markdownBody = markdownBody,
    entryType = EntryType.fromStableId(entryType),
    spaceId = spaceId,
    occurredDate = LocalDate.parse(occurredDate),
    occurredTime = occurredTime?.let(LocalTime::parse),
    occurredZoneId = ZoneId.of(occurredZoneId),
    templateId = ChronicleId.parseOrNull(templateId),
    templateVersion = templateVersion,
    updatedAtUtc = Instant.ofEpochMilli(updatedAtUtc),
)
