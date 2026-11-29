package com.chronicle.journal.data.repository

import androidx.room.withTransaction
import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.database.AttachmentDao
import com.chronicle.journal.core.database.AttachmentEntity
import com.chronicle.journal.core.database.AudioBookmarkDao
import com.chronicle.journal.core.database.AudioBookmarkEntity
import com.chronicle.journal.core.database.ChronicleDatabase
import com.chronicle.journal.core.database.DraftAttachmentCrossRef
import com.chronicle.journal.core.database.DraftLocationEntity
import com.chronicle.journal.core.database.EntryAttachmentCrossRef
import com.chronicle.journal.core.database.EntryAttachmentDao
import com.chronicle.journal.core.database.EntryLocationEntity
import com.chronicle.journal.core.database.LinkedAttachmentRow
import com.chronicle.journal.core.database.LocationDao
import com.chronicle.journal.core.media.ImportedMediaMetadata
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.core.media.MediaImportResult
import com.chronicle.journal.domain.model.AttachmentKind
import com.chronicle.journal.domain.model.AudioBookmark
import com.chronicle.journal.domain.model.EntryAttachment
import com.chronicle.journal.domain.model.EntryLocation
import com.chronicle.journal.domain.model.LocationSource
import com.chronicle.journal.domain.model.TranscriptStatus
import com.chronicle.journal.domain.repository.AttachmentRepository
import com.chronicle.journal.domain.repository.LocationRepository
import com.chronicle.journal.domain.repository.RepoResult
import java.io.File
import java.io.InputStream
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class RoomAttachmentRepository(
    private val database: ChronicleDatabase,
    private val attachmentDao: AttachmentDao,
    private val entryAttachmentDao: EntryAttachmentDao,
    private val audioBookmarkDao: AudioBookmarkDao,
    private val mediaStore: ManagedMediaStore,
    private val clockProvider: ClockProvider,
) : AttachmentRepository {

    override fun observeEntryAttachments(entryId: ChronicleId): Flow<List<EntryAttachment>> =
        entryAttachmentDao.observeForEntry(entryId.value).map { rows -> rows.map { it.toDomain() } }

    override fun observeDraftAttachments(draftId: ChronicleId): Flow<List<EntryAttachment>> =
        entryAttachmentDao.observeForDraft(draftId.value).map { rows -> rows.map { it.toDomain() } }

    override suspend fun getEntryAttachments(entryId: ChronicleId): List<EntryAttachment> =
        entryAttachmentDao.getForEntry(entryId.value).map { it.toDomain() }

    override suspend fun getDraftAttachments(draftId: ChronicleId): List<EntryAttachment> =
        entryAttachmentDao.getForDraft(draftId.value).map { it.toDomain() }

    override suspend fun ensureDraftAttachmentsInitialized(draftId: ChronicleId, entryId: ChronicleId?) {
        if (entryId == null) return
        database.withTransaction {
            val existingDraftRefs = entryAttachmentDao.getRawDraftRefs(draftId.value)
            if (existingDraftRefs.isEmpty()) {
                val entryRefs = entryAttachmentDao.getRawEntryRefs(entryId.value)
                if (entryRefs.isNotEmpty()) {
                    entryAttachmentDao.insertAllDraftRefs(
                        entryRefs.map {
                            DraftAttachmentCrossRef(
                                draftId = draftId.value,
                                attachmentId = it.attachmentId,
                                sortOrder = it.sortOrder,
                                caption = it.caption,
                                displayLabel = it.displayLabel,
                                createdAtUtc = it.createdAtUtc,
                            )
                        },
                    )
                }
            }
        }
    }

    override suspend fun importPhotoToDraft(
        draftId: ChronicleId,
        openInputStream: () -> InputStream?,
        declaredMimeType: String?,
        originalFileName: String?,
    ): RepoResult<EntryAttachment> {
        val imported = withContext(Dispatchers.IO) {
            mediaStore.importEncryptedPhoto(openInputStream, declaredMimeType)
        }
        return when (imported) {
            is MediaImportResult.Failure -> RepoResult.Failure(imported.error)
            is MediaImportResult.Success -> persistImportedToDraft(
                draftId = draftId,
                meta = imported.metadata.copy(originalFileName = originalFileName),
                kind = AttachmentKind.PHOTOGRAPH,
                durationMs = null,
                sampleRateHz = null,
                codec = null,
            )
        }
    }

    override suspend fun importDocumentToDraft(
        draftId: ChronicleId,
        openInputStream: () -> InputStream?,
        declaredMimeType: String?,
        originalFileName: String?,
    ): RepoResult<EntryAttachment> {
        val imported = withContext(Dispatchers.IO) {
            mediaStore.importDocument(openInputStream, declaredMimeType, originalFileName)
        }
        return when (imported) {
            is MediaImportResult.Failure -> RepoResult.Failure(imported.error)
            is MediaImportResult.Success -> persistImportedToDraft(
                draftId = draftId,
                meta = imported.metadata,
                kind = AttachmentKind.DOCUMENT,
                durationMs = null,
                sampleRateHz = null,
                codec = null,
            )
        }
    }

    override suspend fun importAudioToDraft(
        draftId: ChronicleId,
        openInputStream: () -> InputStream?,
        declaredMimeType: String?,
        originalFileName: String?,
        durationMs: Long?,
        sampleRateHz: Int?,
        codec: String?,
    ): RepoResult<EntryAttachment> {
        val imported = withContext(Dispatchers.IO) {
            mediaStore.importAudio(openInputStream, declaredMimeType, originalFileName)
        }
        return when (imported) {
            is MediaImportResult.Failure -> RepoResult.Failure(imported.error)
            is MediaImportResult.Success -> persistImportedToDraft(
                draftId = draftId,
                meta = imported.metadata,
                kind = AttachmentKind.AUDIO,
                durationMs = durationMs,
                sampleRateHz = sampleRateHz,
                codec = codec,
            )
        }
    }

    override suspend fun attachSealedRecordingToDraft(
        draftId: ChronicleId,
        recordingId: ChronicleId,
        stagedFile: File,
        originalFileName: String,
        durationMs: Long,
        sampleRateHz: Int,
        codec: String,
    ): RepoResult<EntryAttachment> {
        val imported = withContext(Dispatchers.IO) {
            mediaStore.sealStagedRecording(recordingId, stagedFile, originalFileName)
        }
        return when (imported) {
            is MediaImportResult.Failure -> RepoResult.Failure(imported.error)
            is MediaImportResult.Success -> persistImportedToDraft(
                draftId = draftId,
                meta = imported.metadata,
                kind = AttachmentKind.AUDIO,
                durationMs = durationMs,
                sampleRateHz = sampleRateHz,
                codec = codec,
            )
        }
    }

    private suspend fun persistImportedToDraft(
        draftId: ChronicleId,
        meta: ImportedMediaMetadata,
        kind: AttachmentKind,
        durationMs: Long?,
        sampleRateHz: Int?,
        codec: String?,
    ): RepoResult<EntryAttachment> {
        val now = clockProvider.nowInstant().toEpochMilli()
        return try {
            val domain = database.withTransaction {
                val existing = entryAttachmentDao.getRawDraftRefs(draftId.value)
                val nextOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
                val entity = AttachmentEntity(
                    id = meta.id.value,
                    mediaType = kind.storageType,
                    sha256Hex = meta.sha256Hex,
                    mimeType = meta.mimeType,
                    byteSize = meta.byteSize,
                    encryptedFileName = meta.encryptedFileName,
                    thumbnailFileName = meta.thumbnailFileName,
                    width = meta.width,
                    height = meta.height,
                    createdAtUtc = now,
                    originalFileName = meta.originalFileName,
                    durationMs = durationMs,
                    sampleRateHz = sampleRateHz,
                    codec = codec,
                    transcriptStatus = if (kind == AttachmentKind.AUDIO) TranscriptStatus.NONE.name else null,
                )
                attachmentDao.upsert(entity)
                val ref = DraftAttachmentCrossRef(
                    draftId = draftId.value,
                    attachmentId = meta.id.value,
                    sortOrder = nextOrder,
                    caption = null,
                    displayLabel = meta.originalFileName,
                    createdAtUtc = now,
                )
                entryAttachmentDao.upsertDraftRef(ref)
                EntryAttachment(
                    id = meta.id,
                    kind = kind,
                    sha256Hex = meta.sha256Hex,
                    mimeType = meta.mimeType,
                    byteSize = meta.byteSize,
                    encryptedFileName = meta.encryptedFileName,
                    thumbnailFileName = meta.thumbnailFileName,
                    width = meta.width,
                    height = meta.height,
                    originalFileName = meta.originalFileName,
                    displayLabel = meta.originalFileName,
                    caption = null,
                    sortOrder = nextOrder,
                    durationMs = durationMs,
                    sampleRateHz = sampleRateHz,
                    codec = codec,
                    transcriptText = null,
                    transcriptLanguage = null,
                    transcriptStatus = TranscriptStatus.NONE,
                    transcriptUpdatedAtUtc = null,
                    createdAtUtc = Instant.ofEpochMilli(now),
                )
            }
            RepoResult.Success(domain)
        } catch (_: Throwable) {
            withContext(Dispatchers.IO) {
                mediaStore.deleteFiles(meta.encryptedFileName, meta.thumbnailFileName)
            }
            RepoResult.Failure(ChronicleError.DatabaseFailure("Failed to attach media to draft."))
        }
    }

    override suspend fun removeDraftAttachment(draftId: ChronicleId, attachmentId: ChronicleId): RepoResult<Unit> {
        return try {
            var toDelete: AttachmentEntity? = null
            database.withTransaction {
                entryAttachmentDao.deleteDraftRef(draftId.value, attachmentId.value)
                if (attachmentDao.countAllReferences(attachmentId.value) == 0) {
                    toDelete = attachmentDao.getById(attachmentId.value)?.also {
                        attachmentDao.deleteById(attachmentId.value)
                    }
                }
            }
            toDelete?.let { att ->
                withContext(Dispatchers.IO) {
                    mediaStore.deleteFiles(att.encryptedFileName, att.thumbnailFileName)
                }
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun removeEntryAttachment(entryId: ChronicleId, attachmentId: ChronicleId): RepoResult<Unit> {
        return try {
            var toDelete: AttachmentEntity? = null
            database.withTransaction {
                entryAttachmentDao.deleteEntryRef(entryId.value, attachmentId.value)
                if (attachmentDao.countAllReferences(attachmentId.value) == 0) {
                    toDelete = attachmentDao.getById(attachmentId.value)?.also {
                        attachmentDao.deleteById(attachmentId.value)
                    }
                }
            }
            toDelete?.let { att ->
                withContext(Dispatchers.IO) {
                    mediaStore.deleteFiles(att.encryptedFileName, att.thumbnailFileName)
                }
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun reorderDraftAttachments(draftId: ChronicleId, orderedIds: List<ChronicleId>): RepoResult<Unit> =
        try {
            database.withTransaction {
                orderedIds.forEachIndexed { idx, attId ->
                    entryAttachmentDao.updateDraftSortOrder(draftId.value, attId.value, idx)
                }
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }

    override suspend fun reorderEntryAttachments(entryId: ChronicleId, orderedIds: List<ChronicleId>): RepoResult<Unit> =
        try {
            database.withTransaction {
                orderedIds.forEachIndexed { idx, attId ->
                    entryAttachmentDao.updateEntrySortOrder(entryId.value, attId.value, idx)
                }
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }

    override suspend fun updateDraftCaption(draftId: ChronicleId, attachmentId: ChronicleId, caption: String?): RepoResult<Unit> =
        try {
            entryAttachmentDao.updateDraftCaption(draftId.value, attachmentId.value, caption?.trim()?.takeIf { it.isNotEmpty() })
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }

    override suspend fun updateDraftLabel(draftId: ChronicleId, attachmentId: ChronicleId, label: String?): RepoResult<Unit> =
        try {
            entryAttachmentDao.updateDraftLabel(draftId.value, attachmentId.value, label?.trim()?.takeIf { it.isNotEmpty() })
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }

    override suspend fun updateEntryCaption(entryId: ChronicleId, attachmentId: ChronicleId, caption: String?): RepoResult<Unit> =
        try {
            entryAttachmentDao.updateEntryCaption(entryId.value, attachmentId.value, caption?.trim()?.takeIf { it.isNotEmpty() })
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }

    override suspend fun updateEntryLabel(entryId: ChronicleId, attachmentId: ChronicleId, label: String?): RepoResult<Unit> =
        try {
            entryAttachmentDao.updateEntryLabel(entryId.value, attachmentId.value, label?.trim()?.takeIf { it.isNotEmpty() })
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }

    override suspend fun saveTranscript(
        attachmentId: ChronicleId,
        transcriptText: String,
        language: String,
        status: String,
    ): RepoResult<Unit> =
        try {
            attachmentDao.updateTranscript(
                attachmentId = attachmentId.value,
                text = transcriptText,
                language = language,
                status = status,
                updatedAtUtc = clockProvider.nowInstant().toEpochMilli(),
            )
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }

    override fun observeAudioBookmarks(attachmentId: ChronicleId): Flow<List<AudioBookmark>> =
        audioBookmarkDao.observeForAttachment(attachmentId.value).map { list -> list.map { it.toDomain() } }

    override suspend fun addAudioBookmark(attachmentId: ChronicleId, positionMs: Long, label: String?): RepoResult<AudioBookmark> {
        if (positionMs < 0L) {
            return RepoResult.Failure(ChronicleError.ValidationFailure("Bookmark position must be non-negative."))
        }
        return try {
            val entity = AudioBookmarkEntity(
                id = ChronicleId.random().value,
                attachmentId = attachmentId.value,
                positionMs = positionMs,
                label = label?.trim()?.takeIf { it.isNotEmpty() },
                createdAtUtc = clockProvider.nowInstant().toEpochMilli(),
            )
            audioBookmarkDao.upsert(entity)
            RepoResult.Success(entity.toDomain())
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }
    }

    override suspend fun updateAudioBookmarkLabel(bookmarkId: ChronicleId, label: String?): RepoResult<Unit> =
        try {
            audioBookmarkDao.updateLabel(bookmarkId.value, label?.trim()?.takeIf { it.isNotEmpty() })
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }

    override suspend fun deleteAudioBookmark(bookmarkId: ChronicleId): RepoResult<Unit> =
        try {
            audioBookmarkDao.deleteById(bookmarkId.value)
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }

    override suspend fun readThumbnailBytes(attachment: EntryAttachment): ByteArray? =
        withContext(Dispatchers.IO) {
            mediaStore.readDecryptedThumbnailBytes(
                attachmentId = attachment.id.value,
                thumbnailFileName = attachment.thumbnailFileName,
                fallbackEncryptedFileName = attachment.encryptedFileName,
            )
        }

    override suspend fun readOriginalImageBytes(attachment: EntryAttachment): ByteArray? =
        withContext(Dispatchers.IO) {
            mediaStore.readDecryptedOriginalBytes(
                attachmentId = attachment.id.value,
                encryptedFileName = attachment.encryptedFileName,
            )
        }

    private fun LinkedAttachmentRow.toDomain(): EntryAttachment = EntryAttachment(
        id = ChronicleId(id),
        kind = AttachmentKind.fromStorageType(mediaType),
        sha256Hex = sha256Hex,
        mimeType = mimeType,
        byteSize = byteSize,
        encryptedFileName = encryptedFileName,
        thumbnailFileName = thumbnailFileName,
        width = width,
        height = height,
        originalFileName = originalFileName,
        displayLabel = displayLabel,
        caption = caption,
        sortOrder = sortOrder,
        durationMs = durationMs,
        sampleRateHz = sampleRateHz,
        codec = codec,
        transcriptText = transcriptText,
        transcriptLanguage = transcriptLanguage,
        transcriptStatus = TranscriptStatus.fromRaw(transcriptStatus),
        transcriptUpdatedAtUtc = transcriptUpdatedAtUtc?.let(Instant::ofEpochMilli),
        createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
    )

    private fun AudioBookmarkEntity.toDomain(): AudioBookmark = AudioBookmark(
        id = ChronicleId(id),
        attachmentId = ChronicleId(attachmentId),
        positionMs = positionMs,
        label = label,
        createdAtUtc = Instant.ofEpochMilli(createdAtUtc),
    )
}

class RoomLocationRepository(
    private val locationDao: LocationDao,
) : LocationRepository {
    override fun observeEntryLocation(entryId: ChronicleId): Flow<EntryLocation?> =
        locationDao.observeForEntry(entryId.value).map { it?.toDomain() }

    override fun observeDraftLocation(draftId: ChronicleId): Flow<EntryLocation?> =
        locationDao.observeForDraft(draftId.value).map { it?.toDomain() }

    override suspend fun getDraftLocation(draftId: ChronicleId): EntryLocation? =
        locationDao.getForDraft(draftId.value)?.toDomain()

    override suspend fun setDraftLocation(draftId: ChronicleId, location: EntryLocation?): RepoResult<Unit> =
        try {
            if (location == null) {
                locationDao.deleteDraftLocation(draftId.value)
            } else {
                locationDao.upsertDraftLocation(
                    DraftLocationEntity(
                        draftId = draftId.value,
                        latitude = location.latitude,
                        longitude = location.longitude,
                        accuracyMeters = location.accuracyMeters,
                        placeName = location.placeName?.trim()?.takeIf { it.isNotEmpty() },
                        source = location.source.name,
                        capturedAtUtc = location.capturedAtUtc.toEpochMilli(),
                    ),
                )
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }

    override suspend fun setEntryLocation(entryId: ChronicleId, location: EntryLocation?): RepoResult<Unit> =
        try {
            if (location == null) {
                locationDao.deleteEntryLocation(entryId.value)
            } else {
                locationDao.upsertEntryLocation(
                    EntryLocationEntity(
                        entryId = entryId.value,
                        latitude = location.latitude,
                        longitude = location.longitude,
                        accuracyMeters = location.accuracyMeters,
                        placeName = location.placeName?.trim()?.takeIf { it.isNotEmpty() },
                        source = location.source.name,
                        capturedAtUtc = location.capturedAtUtc.toEpochMilli(),
                    ),
                )
            }
            RepoResult.Success(Unit)
        } catch (_: Throwable) {
            RepoResult.Failure(ChronicleError.DatabaseFailure())
        }

    private fun EntryLocationEntity.toDomain(): EntryLocation = EntryLocation(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = accuracyMeters,
        placeName = placeName,
        source = LocationSource.fromRaw(source),
        capturedAtUtc = Instant.ofEpochMilli(capturedAtUtc),
    )

    private fun DraftLocationEntity.toDomain(): EntryLocation = EntryLocation(
        latitude = latitude,
        longitude = longitude,
        accuracyMeters = accuracyMeters,
        placeName = placeName,
        source = LocationSource.fromRaw(source),
        capturedAtUtc = Instant.ofEpochMilli(capturedAtUtc),
    )
}
