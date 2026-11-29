package com.chronicle.journal.data.repository

import androidx.room.withTransaction
import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.database.AttachmentDao
import com.chronicle.journal.core.database.AttachmentEntity
import com.chronicle.journal.core.database.ChapterDao
import com.chronicle.journal.core.database.ChapterEntity
import com.chronicle.journal.core.database.ChapterParentLink
import com.chronicle.journal.core.database.ChronicleDatabase
import com.chronicle.journal.core.database.CollectionDao
import com.chronicle.journal.core.database.CollectionEntity
import com.chronicle.journal.core.database.EntryChapterCrossRef
import com.chronicle.journal.core.database.EntryCollectionCrossRef
import com.chronicle.journal.core.database.JournalSpaceEntity
import com.chronicle.journal.core.database.SpaceDao
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.core.media.MediaImportResult
import com.chronicle.journal.domain.model.Chapter
import com.chronicle.journal.domain.model.ChapterWithCount
import com.chronicle.journal.domain.model.CollectionWithCount
import com.chronicle.journal.domain.model.JournalCollection
import com.chronicle.journal.domain.model.JournalSpace
import com.chronicle.journal.domain.model.ManagedAttachment
import com.chronicle.journal.domain.model.SpaceKind
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.CollectionRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SpaceRepository
import java.io.InputStream
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class RoomSpaceRepository(
    private val spaceDao: SpaceDao,
) : SpaceRepository {
    override fun observeSpaces(): Flow<List<JournalSpace>> =
        spaceDao.observeSpaces().map { list -> list.map { it.toDomain() } }
}

class RoomChapterRepository(
    private val database: ChronicleDatabase,
    private val chapterDao: ChapterDao,
    private val attachmentDao: AttachmentDao,
    private val mediaStore: ManagedMediaStore,
    private val clockProvider: ClockProvider,
) : ChapterRepository {

    override fun observeChaptersWithCounts(): Flow<List<ChapterWithCount>> =
        chapterDao.observeAllWithCounts().map { rows ->
            rows.map { row ->
                ChapterWithCount(
                    chapter = Chapter(
                        id = ChronicleId(row.id),
                        parentChapterId = ChronicleId.parseOrNull(row.parentChapterId),
                        title = row.title,
                        description = row.description,
                        coverAttachmentId = ChronicleId.parseOrNull(row.coverAttachmentId),
                        startDate = LocalDate.parse(row.startDate),
                        endDate = row.endDate?.let(LocalDate::parse),
                        createdAtUtc = Instant.ofEpochMilli(row.createdAtUtc),
                        updatedAtUtc = Instant.ofEpochMilli(row.updatedAtUtc),
                    ),
                    entryCount = row.entryCount,
                )
            }
        }

    override fun observeChapter(chapterId: ChronicleId): Flow<Chapter?> =
        chapterDao.observeById(chapterId.value).map { it?.toDomain() }

    override fun observeSubchapters(parentChapterId: ChronicleId): Flow<List<Chapter>> =
        chapterDao.observeChildren(parentChapterId.value).map { list -> list.map { it.toDomain() } }

    override fun observeChaptersForEntry(entryId: ChronicleId): Flow<List<Chapter>> =
        chapterDao.observeChaptersForEntry(entryId.value).map { list -> list.map { it.toDomain() } }

    override suspend fun getChapter(chapterId: ChronicleId): Chapter? =
        chapterDao.getById(chapterId.value)?.toDomain()

    override suspend fun createChapter(
        title: String,
        description: String,
        startDate: LocalDate,
        endDate: LocalDate?,
        parentChapterId: ChronicleId?,
    ): RepoResult<Chapter> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return RepoResult.Failure(ChronicleError.ValidationFailure("Chapter title cannot be empty."))
        }
        if (endDate != null && endDate.isBefore(startDate)) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("End date cannot be earlier than start date."),
            )
        }
        if (parentChapterId != null && chapterDao.getById(parentChapterId.value) == null) {
            return RepoResult.Failure(ChronicleError.ValidationFailure("Selected parent chapter was not found."))
        }

        return try {
            val now = clockProvider.nowInstant().toEpochMilli()
            val entity = ChapterEntity(
                id = ChronicleId.random().value,
                parentChapterId = parentChapterId?.value,
                title = cleanTitle,
                description = description.trim(),
                coverAttachmentId = null,
                startDate = startDate.toString(),
                endDate = endDate?.toString(),
                createdAtUtc = now,
                updatedAtUtc = now,
            )
            chapterDao.upsert(entity)
            RepoResult.Success(entity.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun updateChapter(
        chapterId: ChronicleId,
        title: String,
        description: String,
        startDate: LocalDate,
        endDate: LocalDate?,
        parentChapterId: ChronicleId?,
    ): RepoResult<Chapter> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return RepoResult.Failure(ChronicleError.ValidationFailure("Chapter title cannot be empty."))
        }
        if (endDate != null && endDate.isBefore(startDate)) {
            return RepoResult.Failure(
                ChronicleError.ValidationFailure("End date cannot be earlier than start date."),
            )
        }

        val existing = chapterDao.getById(chapterId.value)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Chapter not found."))

        if (parentChapterId != null) {
            val links = chapterDao.getAllParentLinks()
            if (wouldCreateCycle(chapterId.value, parentChapterId.value, links)) {
                return RepoResult.Failure(
                    ChronicleError.ValidationFailure("A chapter cannot be placed inside itself or its own subchapters."),
                )
            }
        }

        return try {
            val updated = existing.copy(
                title = cleanTitle,
                description = description.trim(),
                startDate = startDate.toString(),
                endDate = endDate?.toString(),
                parentChapterId = parentChapterId?.value,
                updatedAtUtc = clockProvider.nowInstant().toEpochMilli(),
            )
            chapterDao.upsert(updated)
            RepoResult.Success(updated.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun deleteChapter(
        chapterId: ChronicleId,
        reparentToGrandparent: Boolean,
    ): RepoResult<Unit> {
        return try {
            var oldCover: AttachmentEntity? = null
            database.withTransaction {
                val existing = chapterDao.getById(chapterId.value) ?: return@withTransaction
                val newParentId = if (reparentToGrandparent) existing.parentChapterId else null
                chapterDao.reparentChildren(chapterId.value, newParentId)
                chapterDao.deleteById(chapterId.value)
                oldCover = existing.coverAttachmentId?.let { attId ->
                    if (attachmentDao.countChapterCoverRefs(attId) == 0) {
                        attachmentDao.getById(attId)?.also { attachmentDao.deleteById(attId) }
                    } else null
                }
            }
            oldCover?.let { cov ->
                withContext(Dispatchers.IO) {
                    mediaStore.deleteFiles(cov.encryptedFileName, cov.thumbnailFileName)
                }
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun setEntryChapter(
        entryId: ChronicleId,
        chapterId: ChronicleId,
        assigned: Boolean,
    ): RepoResult<Unit> {
        return try {
            if (assigned) {
                chapterDao.addEntryChapterRef(EntryChapterCrossRef(entryId.value, chapterId.value))
            } else {
                chapterDao.removeEntryChapterRef(entryId.value, chapterId.value)
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun setChapterCover(
        chapterId: ChronicleId,
        openInputStream: () -> InputStream?,
        declaredMimeType: String?,
    ): RepoResult<Chapter> {
        val importResult = withContext(Dispatchers.IO) {
            mediaStore.importEncryptedPhoto(openInputStream, declaredMimeType)
        }
        val imported = when (importResult) {
            is MediaImportResult.Failure -> return RepoResult.Failure(importResult.error)
            is MediaImportResult.Success -> importResult.metadata
        }

        return try {
            var previousCover: AttachmentEntity? = null
            val updatedChapter = database.withTransaction {
                val existing = chapterDao.getById(chapterId.value)
                    ?: throw IllegalStateException("Chapter not found.")
                val now = clockProvider.nowInstant().toEpochMilli()
                attachmentDao.upsert(
                    AttachmentEntity(
                        id = imported.id.value,
                        mediaType = "CHAPTER_COVER",
                        sha256Hex = imported.sha256Hex,
                        mimeType = imported.mimeType,
                        byteSize = imported.byteSize,
                        encryptedFileName = imported.encryptedFileName,
                        thumbnailFileName = imported.thumbnailFileName,
                        width = imported.width,
                        height = imported.height,
                        createdAtUtc = now,
                    ),
                )
                val updated = existing.copy(
                    coverAttachmentId = imported.id.value,
                    updatedAtUtc = now,
                )
                chapterDao.upsert(updated)
                previousCover = existing.coverAttachmentId?.let { prevId ->
                    if (prevId != imported.id.value && attachmentDao.countChapterCoverRefs(prevId) == 0) {
                        attachmentDao.getById(prevId)?.also { attachmentDao.deleteById(prevId) }
                    } else null
                }
                updated.toDomain()
            }
            previousCover?.let { old ->
                withContext(Dispatchers.IO) {
                    mediaStore.deleteFiles(old.encryptedFileName, old.thumbnailFileName)
                }
            }
            RepoResult.Success(updatedChapter)
        } catch (_: Throwable) {
            withContext(Dispatchers.IO) {
                mediaStore.deleteFiles(imported.encryptedFileName, imported.thumbnailFileName)
            }
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun removeChapterCover(chapterId: ChronicleId): RepoResult<Unit> {
        return try {
            var oldCover: AttachmentEntity? = null
            database.withTransaction {
                val existing = chapterDao.getById(chapterId.value) ?: return@withTransaction
                val prevId = existing.coverAttachmentId ?: return@withTransaction
                chapterDao.upsert(
                    existing.copy(
                        coverAttachmentId = null,
                        updatedAtUtc = clockProvider.nowInstant().toEpochMilli(),
                    ),
                )
                if (attachmentDao.countChapterCoverRefs(prevId) == 0) {
                    oldCover = attachmentDao.getById(prevId)?.also { attachmentDao.deleteById(prevId) }
                }
            }
            oldCover?.let { old ->
                withContext(Dispatchers.IO) {
                    mediaStore.deleteFiles(old.encryptedFileName, old.thumbnailFileName)
                }
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun getCoverAttachment(attachmentId: ChronicleId): ManagedAttachment? =
        attachmentDao.getById(attachmentId.value)?.toDomain()

    override suspend fun readCoverThumbnailBytes(attachment: ManagedAttachment): ByteArray? =
        withContext(Dispatchers.IO) {
            mediaStore.readDecryptedThumbnailBytes(
                attachmentId = attachment.id.value,
                thumbnailFileName = attachment.thumbnailFileName,
                fallbackEncryptedFileName = attachment.encryptedFileName,
            )
        }

    companion object {
        fun wouldCreateCycle(
            chapterId: String,
            proposedParentId: String,
            allLinks: List<ChapterParentLink>,
        ): Boolean {
            if (chapterId == proposedParentId) return true
            val parentMap = allLinks.associate { it.id to it.parentChapterId }
            var current: String? = proposedParentId
            val visited = hashSetOf<String>()
            while (current != null) {
                if (current == chapterId) return true
                if (!visited.add(current)) return true
                current = parentMap[current]
            }
            return false
        }
    }
}

class RoomCollectionRepository(
    private val collectionDao: CollectionDao,
    private val clockProvider: ClockProvider,
) : CollectionRepository {

    override fun observeCollectionsWithCounts(): Flow<List<CollectionWithCount>> =
        collectionDao.observeAllWithCounts().map { rows ->
            rows.map { row ->
                CollectionWithCount(
                    collection = JournalCollection(
                        id = ChronicleId(row.id),
                        title = row.title,
                        description = row.description,
                        createdAtUtc = Instant.ofEpochMilli(row.createdAtUtc),
                        updatedAtUtc = Instant.ofEpochMilli(row.updatedAtUtc),
                    ),
                    entryCount = row.entryCount,
                )
            }
        }

    override fun observeCollectionsForEntry(entryId: ChronicleId): Flow<List<JournalCollection>> =
        collectionDao.observeCollectionsForEntry(entryId.value).map { list -> list.map { it.toDomain() } }

    override suspend fun createCollection(title: String, description: String): RepoResult<JournalCollection> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return RepoResult.Failure(ChronicleError.ValidationFailure("Collection title cannot be empty."))
        }
        return try {
            val now = clockProvider.nowInstant().toEpochMilli()
            val entity = CollectionEntity(
                id = ChronicleId.random().value,
                title = cleanTitle,
                description = description.trim(),
                createdAtUtc = now,
                updatedAtUtc = now,
            )
            collectionDao.upsert(entity)
            RepoResult.Success(entity.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun updateCollection(
        collectionId: ChronicleId,
        title: String,
        description: String,
    ): RepoResult<JournalCollection> {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            return RepoResult.Failure(ChronicleError.ValidationFailure("Collection title cannot be empty."))
        }
        val existing = collectionDao.getById(collectionId.value)
            ?: return RepoResult.Failure(ChronicleError.ValidationFailure("Collection not found."))

        return try {
            val updated = existing.copy(
                title = cleanTitle,
                description = description.trim(),
                updatedAtUtc = clockProvider.nowInstant().toEpochMilli(),
            )
            collectionDao.upsert(updated)
            RepoResult.Success(updated.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun deleteCollection(collectionId: ChronicleId): RepoResult<Unit> {
        return try {
            collectionDao.deleteById(collectionId.value)
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun setEntryCollection(
        entryId: ChronicleId,
        collectionId: ChronicleId,
        assigned: Boolean,
    ): RepoResult<Unit> {
        return try {
            if (assigned) {
                collectionDao.addEntryCollectionRef(EntryCollectionCrossRef(entryId.value, collectionId.value))
            } else {
                collectionDao.removeEntryCollectionRef(entryId.value, collectionId.value)
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }
}

private fun JournalSpaceEntity.toDomain(): JournalSpace = JournalSpace(
    id = id,
    kind = SpaceKind.valueOf(kind),
    name = name,
    description = description,
)

private fun ChapterEntity.toDomain(): Chapter = Chapter(
    id = ChronicleId(id),
    parentChapterId = ChronicleId.parseOrNull(parentChapterId),
    title = title,
    description = description,
    coverAttachmentId = ChronicleId.parseOrNull(coverAttachmentId),
    startDate = LocalDate.parse(startDate),
    endDate = endDate?.let(LocalDate::parse),
    createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
    updatedAtUtc = Instant.ofEpochMilli(updatedAtUtc),
)

private fun CollectionEntity.toDomain(): JournalCollection = JournalCollection(
    id = ChronicleId(id),
    title = title,
    description = description,
    createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
    updatedAtUtc = Instant.ofEpochMilli(updatedAtUtc),
)

private fun AttachmentEntity.toDomain(): ManagedAttachment = ManagedAttachment(
    id = ChronicleId(id),
    mediaType = mediaType,
    sha256Hex = sha256Hex,
    mimeType = mimeType,
    byteSize = byteSize,
    encryptedFileName = encryptedFileName,
    thumbnailFileName = thumbnailFileName,
    width = width,
    height = height,
    createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
)
