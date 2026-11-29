package com.chronicle.journal.core.backup

import android.os.StatFs
import androidx.room.withTransaction
import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.common.ResourceLimits
import com.chronicle.journal.core.database.AttachmentEntity
import com.chronicle.journal.core.database.AudioBookmarkEntity
import com.chronicle.journal.core.database.CategoryEntity
import com.chronicle.journal.core.database.ChapterEntity
import com.chronicle.journal.core.database.ChronicleDatabase
import com.chronicle.journal.core.database.ChronicleMigrations
import com.chronicle.journal.core.database.CollectionEntity
import com.chronicle.journal.core.database.DecisionEntity
import com.chronicle.journal.core.database.DecisionReviewEntity
import com.chronicle.journal.core.database.DecisionTagCrossRef
import com.chronicle.journal.core.database.DeletedEntryMarkerEntity
import com.chronicle.journal.core.database.DraftAttachmentCrossRef
import com.chronicle.journal.core.database.DraftLocationEntity
import com.chronicle.journal.core.database.EntryAttachmentCrossRef
import com.chronicle.journal.core.database.EntryChapterCrossRef
import com.chronicle.journal.core.database.EntryCollectionCrossRef
import com.chronicle.journal.core.database.EntryLocationEntity
import com.chronicle.journal.core.database.EntryRevisionEntity
import com.chronicle.journal.core.database.EntryTagCrossRef
import com.chronicle.journal.core.database.FutureLetterEntity
import com.chronicle.journal.core.database.JournalDraftEntity
import com.chronicle.journal.core.database.JournalEntryEntity
import com.chronicle.journal.core.database.JournalSpaceEntity
import com.chronicle.journal.core.database.JournalTemplateEntity
import com.chronicle.journal.core.database.LessonEntity
import com.chronicle.journal.core.database.LessonTagCrossRef
import com.chronicle.journal.core.database.LocalReminderEntity
import com.chronicle.journal.core.database.ReflectionMetadataEntity
import com.chronicle.journal.core.database.RevisionAttachmentRefEntity
import com.chronicle.journal.core.database.TagEntity
import com.chronicle.journal.core.database.TemplateVersionEntity
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.core.work.LocalReminderScheduler
import com.chronicle.journal.domain.repository.SearchAndAnalyticsRepository
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.ThemeMode
import com.chronicle.journal.domain.repository.PreferencesRepository
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class BackupSummary(
    val archiveUuid: String,
    val entryCount: Int,
    val draftCount: Int,
    val revisionCount: Int,
    val chapterCount: Int,
    val collectionCount: Int,
    val attachmentCount: Int,
    val archiveByteSize: Long,
)

data class RestorePreview(
    val manifest: ChronicleManifest,
    val isDestinationEmpty: Boolean,
    val stagedArchiveFile: File,
)

sealed interface BackupOperationResult<out T> {
    data class Success<T>(val value: T) : BackupOperationResult<T>
    data class Failure(val error: ChronicleError) : BackupOperationResult<Nothing>
}

/**
 * Phase 1C Early Portable Encrypted Backup & Empty-Destination Recovery engine.
 * Reuses the versioned `.chronicle` format and streaming CHR2 AEAD container.
 */
class EarlyBackupRestoreManager(
    private val database: ChronicleDatabase,
    private val mediaStore: ManagedMediaStore,
    private val preferencesRepository: PreferencesRepository,
    private val clockProvider: ClockProvider,
    private val stagingRootDir: File,
    private val appVersionName: String = "0.4.0-phase4",
    private val appVersionCode: Int = 7,
    private val reminderScheduler: LocalReminderScheduler? = null,
    private val searchAndAnalyticsRepository: SearchAndAnalyticsRepository? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val operationMutex = Mutex()

    suspend fun isJournalEmpty(): Boolean = withContext(Dispatchers.IO) {
        database.journalEntryDao().countAll() == 0 &&
            database.journalDraftDao().countAll() == 0 &&
            database.templateDao().countAllTemplates() == 0 &&
            database.chapterDao().getAll().isEmpty() &&
            database.collectionDao().getAll().isEmpty() &&
            database.tagDao().getAll().isEmpty() &&
            database.categoryDao().getAll().isEmpty() &&
            database.lessonDao().getAll().isEmpty() &&
            database.decisionDao().getAll().isEmpty() &&
            database.futureLetterDao().getAll().isEmpty()
    }

    suspend fun createVerifiedBackup(
        password: CharArray,
        openDestinationStream: () -> OutputStream?,
        profile: ResourceLimits.ArchiveResourceProfile = ResourceLimits.ArchiveResourceProfile(),
        iterations: Int = StreamingChronicleContainer.DEFAULT_ITERATIONS,
    ): BackupOperationResult<BackupSummary> = operationMutex.withLock {
        withContext(Dispatchers.IO) {
            if (password.isEmpty()) {
                return@withContext BackupOperationResult.Failure(
                    ChronicleError.ValidationFailure("Enter a backup password."),
                )
            }
            val sessionDir = File(stagingRootDir, "backup_${ChronicleId.random().value}").apply { mkdirs() }
            val plainZipFile = File(sessionDir, "payload.zip")
            val encryptedFile = File(sessionDir, "archive.chronicle")

            try {
                // Consistent DB snapshot inside transaction
                val snapshot = database.withTransaction {
                    SnapshotData(
                        spaces = database.spaceDao().getAll(),
                        entries = database.journalEntryDao().getAll(),
                        drafts = database.journalDraftDao().getAll(),
                        revisions = database.revisionDao().getAll(),
                        chapters = database.chapterDao().getAll(),
                        collections = database.collectionDao().getAll(),
                        templates = database.templateDao().getAllTemplates(),
                        templateVersions = database.templateDao().getAllVersions(),
                        tags = database.tagDao().getAll(),
                        categories = database.categoryDao().getAll(),
                        deletedMarkers = database.deletedEntryMarkerDao().getAll(),
                        attachments = database.attachmentDao().getAll(),
                        entryChapters = database.chapterDao().getAllCrossRefs(),
                        entryCollections = database.collectionDao().getAllCrossRefs(),
                        entryTags = database.tagDao().getAllCrossRefs(),
                        entryAttachments = database.entryAttachmentDao().getAllEntryRefs(),
                        draftAttachments = database.entryAttachmentDao().getAllDraftRefs(),
                        revisionAttachments = database.entryAttachmentDao().getAllRevisionRefs(),
                        audioBookmarks = database.audioBookmarkDao().getAll(),
                        entryLocations = database.locationDao().getAllEntryLocations(),
                        draftLocations = database.locationDao().getAllDraftLocations(),
                        reflections = database.reflectionDao().getAll(),
                        lessons = database.lessonDao().getAll(),
                        lessonTags = database.lessonDao().getAllTagCrossRefs(),
                        decisions = database.decisionDao().getAll(),
                        decisionReviews = database.decisionDao().getAllReviews(),
                        decisionTags = database.decisionDao().getAllTagCrossRefs(),
                        futureLetters = database.futureLetterDao().getAll(),
                        localReminders = database.reminderDao().getAll(),
                    )
                }

                val prefs = preferencesRepository.preferences.first()
                val prefDto = BackupPreferencesDto(
                    themeMode = prefs.themeMode.name,
                    dynamicColorEnabled = prefs.dynamicColorEnabled,
                    defaultEditorMode = prefs.defaultEditorMode.name,
                    trashRetentionDays = prefs.trashRetentionDays,
                    selectedSpaceFilter = prefs.selectedSpaceFilter.name,
                    locationTaggingEnabled = prefs.locationTaggingEnabled,
                    preferPreciseLocation = prefs.preferPreciseLocation,
                    defaultPlaybackSpeed = prefs.defaultPlaybackSpeed,
                    preferredTranscriptionLanguage = prefs.preferredTranscriptionLanguage,
                    memoriesEnabled = prefs.memoriesEnabled,
                )

                val estimatedBytes = snapshot.attachments.sumOf { it.byteSize } +
                    snapshot.entries.sumOf { it.markdownBody.length.toLong() } +
                    snapshot.revisions.sumOf { it.markdownSnapshot.length.toLong() }
                val requiredBytes = ResourceLimits.requiredStagingBytes(estimatedBytes)
                val availableBytes = StatFs(stagingRootDir.absolutePath).availableBytes
                if (!ResourceLimits.hasSufficientStorage(availableBytes, requiredBytes)) {
                    return@withContext BackupOperationResult.Failure(
                        ChronicleError.InsufficientStorage(requiredBytes, availableBytes),
                    )
                }

                val checksums = linkedMapOf<String, String>()
                var totalUncompressed = 0L
                val archiveUuid = ChronicleId.random().value
                val attachmentDtos = mutableListOf<BackupAttachmentDto>()

                ZipOutputStream(BufferedOutputStream(plainZipFile.outputStream())).use { zos ->
                    fun writeJson(path: String, text: String) {
                        val bytes = text.encodeToByteArray()
                        totalUncompressed = ResourceLimits.checkedAdd(
                            totalUncompressed,
                            StreamingChronicleContainer.writeZipEntryWithSha256(zos, path, checksums) {
                                it.write(bytes)
                            },
                        )
                    }

                    writeJson("data/spaces.json", json.encodeToString(snapshot.spaces.map {
                        BackupSpaceDto(it.id, it.kind, it.name, it.description)
                    }))
                    writeJson("data/entries.json", json.encodeToString(snapshot.entries.map {
                        BackupEntryDto(
                            id = it.id, title = it.title, markdownBody = it.markdownBody,
                            entryType = it.entryType, spaceId = it.spaceId, occurredDate = it.occurredDate,
                            occurredTime = it.occurredTime, occurredZoneId = it.occurredZoneId,
                            createdAtUtc = it.createdAtUtc, updatedAtUtc = it.updatedAtUtc,
                            publishedAtUtc = it.publishedAtUtc, status = it.status,
                            templateId = it.templateId, templateVersion = it.templateVersion,
                            version = it.version, currentRevisionId = it.currentRevisionId,
                            isFavorite = it.isFavorite, isBookmarked = it.isBookmarked,
                            excludeFromMemories = it.excludeFromMemories,
                            categoryId = it.categoryId, archivedAtUtc = it.archivedAtUtc,
                            deletedAtUtc = it.deletedAtUtc, preTrashStatus = it.preTrashStatus,
                            isLocked = it.isLocked,
                        )
                    }))
                    writeJson("data/drafts.json", json.encodeToString(snapshot.drafts.map {
                        BackupDraftDto(
                            id = it.id, entryId = it.entryId, title = it.title,
                            markdownBody = it.markdownBody, entryType = it.entryType, spaceId = it.spaceId,
                            occurredDate = it.occurredDate, occurredTime = it.occurredTime,
                            occurredZoneId = it.occurredZoneId, templateId = it.templateId,
                            templateVersion = it.templateVersion, updatedAtUtc = it.updatedAtUtc,
                        )
                    }))
                    writeJson("data/revisions.json", json.encodeToString(snapshot.revisions.map {
                        BackupRevisionDto(
                            id = it.id, entryId = it.entryId, parentRevisionId = it.parentRevisionId,
                            revisionNumber = it.revisionNumber, titleSnapshot = it.titleSnapshot,
                            markdownSnapshot = it.markdownSnapshot, entryTypeSnapshot = it.entryTypeSnapshot,
                            occurredDateSnapshot = it.occurredDateSnapshot,
                            occurredTimeSnapshot = it.occurredTimeSnapshot,
                            occurredZoneIdSnapshot = it.occurredZoneIdSnapshot,
                            isOriginalPublished = it.isOriginalPublished,
                            isMigratedBaseline = it.isMigratedBaseline, isPinned = it.isPinned,
                            hasExternalReference = it.hasExternalReference, createdAtUtc = it.createdAtUtc,
                        )
                    }))
                    writeJson("data/chapters.json", json.encodeToString(snapshot.chapters.map {
                        BackupChapterDto(
                            id = it.id, parentChapterId = it.parentChapterId, title = it.title,
                            description = it.description, coverAttachmentId = it.coverAttachmentId,
                            startDate = it.startDate, endDate = it.endDate,
                            createdAtUtc = it.createdAtUtc, updatedAtUtc = it.updatedAtUtc,
                        )
                    }))
                    writeJson("data/collections.json", json.encodeToString(snapshot.collections.map {
                        BackupCollectionDto(
                            id = it.id, title = it.title, description = it.description,
                            createdAtUtc = it.createdAtUtc, updatedAtUtc = it.updatedAtUtc,
                        )
                    }))
                    writeJson("data/templates.json", json.encodeToString(snapshot.templates.map {
                        BackupTemplateDto(
                            id = it.id, name = it.name, defaultEntryType = it.defaultEntryType,
                            latestVersion = it.latestVersion, createdAtUtc = it.createdAtUtc,
                            updatedAtUtc = it.updatedAtUtc,
                        )
                    }))
                    writeJson("data/template_versions.json", json.encodeToString(snapshot.templateVersions.map {
                        BackupTemplateVersionDto(
                            id = it.id, templateId = it.templateId, versionNumber = it.versionNumber,
                            markdownContent = it.markdownContent, promptsJson = it.promptsJson,
                            createdAtUtc = it.createdAtUtc,
                        )
                    }))
                    writeJson("data/tags.json", json.encodeToString(snapshot.tags.map {
                        BackupTagDto(it.id, it.name, it.normalizedName, it.createdAtUtc)
                    }))
                    writeJson("data/categories.json", json.encodeToString(snapshot.categories.map {
                        BackupCategoryDto(it.id, it.name, it.normalizedName, it.createdAtUtc)
                    }))
                    writeJson("data/deleted_markers.json", json.encodeToString(snapshot.deletedMarkers.map {
                        BackupDeletedMarkerDto(it.entryId, it.deletedAtUtc)
                    }))
                    writeJson("data/relationships.json", json.encodeToString(BackupRelationshipsDto(
                        entryChapters = snapshot.entryChapters.map { BackupCrossRefDto(it.entryId, it.chapterId) },
                        entryCollections = snapshot.entryCollections.map { BackupCrossRefDto(it.entryId, it.collectionId) },
                        entryTags = snapshot.entryTags.map { BackupCrossRefDto(it.entryId, it.tagId) },
                        entryAttachments = snapshot.entryAttachments.map {
                            BackupAttachmentRefDto(it.entryId, it.attachmentId, it.sortOrder, it.caption, it.displayLabel, it.createdAtUtc)
                        },
                        draftAttachments = snapshot.draftAttachments.map {
                            BackupAttachmentRefDto(it.draftId, it.attachmentId, it.sortOrder, it.caption, it.displayLabel, it.createdAtUtc)
                        },
                        revisionAttachments = snapshot.revisionAttachments.map {
                            BackupAttachmentRefDto(it.revisionId, it.attachmentId, it.sortOrder, it.caption, it.displayLabel)
                        },
                        audioBookmarks = snapshot.audioBookmarks.map {
                            BackupAudioBookmarkDto(it.id, it.attachmentId, it.positionMs, it.label, it.createdAtUtc)
                        },
                        entryLocations = snapshot.entryLocations.map {
                            BackupLocationDto(it.entryId, it.latitude, it.longitude, it.accuracyMeters, it.placeName, it.source, it.capturedAtUtc)
                        },
                        draftLocations = snapshot.draftLocations.map {
                            BackupLocationDto(it.draftId, it.latitude, it.longitude, it.accuracyMeters, it.placeName, it.source, it.capturedAtUtc)
                        },
                    )))

                    for (att in snapshot.attachments) {
                        val folder = when (att.mediaType) {
                            "AUDIO" -> "audio"
                            "DOCUMENT" -> "documents"
                            else -> "photographs"
                        }
                        val archivePath = "attachments/$folder/${att.id}.bin"
                        val written = StreamingChronicleContainer.writeZipEntryWithSha256(zos, archivePath, checksums) { out ->
                            val found = mediaStore.readDecryptedOriginalToStream(att.id, att.encryptedFileName, out)
                            require(found) { "Missing encrypted attachment blob for ${att.id}" }
                        }
                        totalUncompressed = ResourceLimits.checkedAdd(totalUncompressed, written)
                        attachmentDtos += BackupAttachmentDto(
                            id = att.id, mediaType = att.mediaType, sha256Hex = att.sha256Hex,
                            mimeType = att.mimeType, byteSize = att.byteSize, archivePath = archivePath,
                            width = att.width, height = att.height, createdAtUtc = att.createdAtUtc,
                            originalFileName = att.originalFileName, durationMs = att.durationMs,
                            sampleRateHz = att.sampleRateHz, codec = att.codec,
                            transcriptText = att.transcriptText, transcriptLanguage = att.transcriptLanguage,
                            transcriptStatus = att.transcriptStatus, transcriptUpdatedAtUtc = att.transcriptUpdatedAtUtc,
                        )
                    }
                    writeJson("data/attachments.json", json.encodeToString(attachmentDtos))
                    writeJson("data/phase3_structured.json", json.encodeToString(BackupPhase3BundleDto(
                        reflections = snapshot.reflections.map {
                            BackupReflectionMetadataDto(
                                it.entryId, it.reflectionKind, it.periodStartDate, it.periodEndDate,
                                it.systemTemplateId, it.templateTitleSnapshot, it.referencedEntryIdsJson,
                                it.isCompleted, it.createdAtUtc, it.updatedAtUtc,
                            )
                        },
                        lessons = snapshot.lessons.map {
                            BackupLessonDto(
                                it.id, it.title, it.description, it.contextText, it.practicalTakeaway,
                                it.sourceEntryId, it.sourceRevisionId, it.sourceExcerpt, it.categoryId,
                                it.spaceId, it.isFavorite, it.createdAtUtc, it.updatedAtUtc,
                            )
                        },
                        lessonTags = snapshot.lessonTags.map { BackupCrossRefDto(it.lessonId, it.tagId) },
                        decisions = snapshot.decisions.map {
                            BackupDecisionDto(
                                it.id, it.entryId, it.title, it.decisionDate, it.contextStatement,
                                it.alternativesJson, it.chosenOption, it.rationale, it.assumptions,
                                it.expectedOutcome, it.risks, it.confidenceLevel, it.status,
                                it.categoryId, it.spaceId, it.createdAtUtc, it.updatedAtUtc,
                            )
                        },
                        decisionReviews = snapshot.decisionReviews.map {
                            BackupDecisionReviewDto(
                                it.id, it.decisionId, it.scheduledDate, it.completedDate, it.status,
                                it.observedOutcome, it.outcomeComparison, it.assumptionsOutcome,
                                it.lessonsLearned, it.decisionRemainsAppropriate, it.followUpAction,
                                it.sourceEntryIdsJson, it.createdAtUtc, it.updatedAtUtc,
                            )
                        },
                        decisionTags = snapshot.decisionTags.map { BackupCrossRefDto(it.decisionId, it.tagId) },
                        futureLetters = snapshot.futureLetters.map {
                            BackupFutureLetterDto(
                                it.id, it.entryId, it.titleSnapshot, it.writtenDate, it.revealDate,
                                it.spaceId, it.status, it.openedAtUtc, it.openedEarly, it.followUpNote,
                                it.createdAtUtc, it.updatedAtUtc,
                            )
                        },
                        localReminders = snapshot.localReminders.map {
                            BackupLocalReminderDto(
                                it.id, it.kind, it.targetId, it.triggerDate, it.status,
                                it.workName, it.createdAtUtc, it.updatedAtUtc,
                            )
                        },
                    )))
                    writeJson("settings/preferences.json", json.encodeToString(prefDto))
                    writeJson("integrity/checksums.json", json.encodeToString(checksums))

                    val manifest = ChronicleManifest(
                        formatVersion = StreamingChronicleContainer.CONTAINER_FORMAT_VERSION.toInt(),
                        minimumReaderVersion = StreamingChronicleContainer.CONTAINER_FORMAT_VERSION.toInt(),
                        archiveUuid = archiveUuid,
                        appVersionName = appVersionName,
                        appVersionCode = appVersionCode,
                        createdAtUtc = clockProvider.nowInstant().toString(),
                        entityCounts = mapOf(
                            "entries" to snapshot.entries.size,
                            "drafts" to snapshot.drafts.size,
                            "revisions" to snapshot.revisions.size,
                            "chapters" to snapshot.chapters.size,
                            "collections" to snapshot.collections.size,
                            "templates" to snapshot.templates.size,
                            "tags" to snapshot.tags.size,
                            "categories" to snapshot.categories.size,
                        ),
                        attachmentCount = attachmentDtos.size,
                        logicalUncompressedBytes = totalUncompressed,
                        checksumAlgorithm = "SHA-256",
                        encryptionFormat = "PBKDF2-HMAC-SHA256+AES-256-GCM-CHUNKED",
                    )
                    val manifestBytes = json.encodeToString(manifest).encodeToByteArray()
                    zos.putNextEntry(java.util.zip.ZipEntry("manifest.json"))
                    zos.write(manifestBytes)
                    zos.closeEntry()
                }

                val totalFiles = checksums.size + 1
                val limitResult = ResourceLimits.validateArchiveLimits(totalUncompressed, totalFiles, profile)
                if (limitResult is ResourceLimits.ValidationResult.Invalid) {
                    return@withContext BackupOperationResult.Failure(
                        ChronicleError.ValidationFailure(limitResult.reason),
                    )
                }

                BufferedInputStream(plainZipFile.inputStream()).use { plainIn ->
                    BufferedOutputStream(encryptedFile.outputStream()).use { encOut ->
                        StreamingChronicleContainer.encryptStream(plainIn, encOut, password, iterations)
                    }
                }
                plainZipFile.delete()

                // Verify staged encrypted archive before publishing to SAF destination
                verifyEncryptedArchive(encryptedFile, password, profile)

                val destOut = openDestinationStream()
                    ?: return@withContext BackupOperationResult.Failure(
                        ChronicleError.StorageUnavailable("Unable to write to the selected backup destination."),
                    )
                destOut.use { out ->
                    BufferedInputStream(encryptedFile.inputStream()).use { encIn ->
                        encIn.copyTo(out, ResourceLimits.STREAM_BUFFER_BYTES)
                    }
                }

                BackupOperationResult.Success(
                    BackupSummary(
                        archiveUuid = archiveUuid,
                        entryCount = snapshot.entries.size,
                        draftCount = snapshot.drafts.size,
                        revisionCount = snapshot.revisions.size,
                        chapterCount = snapshot.chapters.size,
                        collectionCount = snapshot.collections.size,
                        attachmentCount = attachmentDtos.size,
                        archiveByteSize = encryptedFile.length(),
                    ),
                )
            } catch (e: IllegalArgumentException) {
                BackupOperationResult.Failure(ChronicleError.ValidationFailure(e.message ?: "Backup validation failed."))
            } catch (_: Throwable) {
                BackupOperationResult.Failure(ChronicleError.BackupFailure())
            } finally {
                sessionDir.deleteRecursively()
            }
        }
    }

    suspend fun inspectBackup(
        openSourceStream: () -> InputStream?,
        password: CharArray,
        profile: ResourceLimits.ArchiveResourceProfile = ResourceLimits.ArchiveResourceProfile(),
    ): BackupOperationResult<RestorePreview> = operationMutex.withLock {
        withContext(Dispatchers.IO) {
            if (password.isEmpty()) {
                return@withContext BackupOperationResult.Failure(
                    ChronicleError.ValidationFailure("Enter the backup password."),
                )
            }
            stagingRootDir.mkdirs()
            val stagedFile = File(stagingRootDir, "restore_staged_${ChronicleId.random().value}.chronicle")
            try {
                val input = openSourceStream()
                    ?: return@withContext BackupOperationResult.Failure(
                        ChronicleError.StorageUnavailable("Unable to read selected backup file."),
                    )
                input.use { src ->
                    BufferedOutputStream(stagedFile.outputStream()).use { dst ->
                        src.copyTo(dst, ResourceLimits.STREAM_BUFFER_BYTES)
                    }
                }
                val manifest = verifyEncryptedArchive(stagedFile, password, profile)
                val emptyDest = isJournalEmpty()
                BackupOperationResult.Success(
                    RestorePreview(
                        manifest = manifest,
                        isDestinationEmpty = emptyDest,
                        stagedArchiveFile = stagedFile,
                    ),
                )
            } catch (_: AEADBadTagException) {
                stagedFile.delete()
                BackupOperationResult.Failure(
                    ChronicleError.CryptographicFailure("Incorrect password or corrupted backup archive."),
                )
            } catch (e: IllegalArgumentException) {
                stagedFile.delete()
                BackupOperationResult.Failure(
                    ChronicleError.UnsupportedFormat(e.message ?: "Unsupported or invalid backup archive."),
                )
            } catch (_: Throwable) {
                stagedFile.delete()
                BackupOperationResult.Failure(
                    ChronicleError.RestorationFailure("Unable to verify the selected backup archive."),
                )
            }
        }
    }

    suspend fun restoreIntoEmptyJournal(
        stagedArchiveFile: File,
        password: CharArray,
        profile: ResourceLimits.ArchiveResourceProfile = ResourceLimits.ArchiveResourceProfile(),
    ): BackupOperationResult<BackupSummary> = operationMutex.withLock {
        withContext(Dispatchers.IO) {
            if (!isJournalEmpty()) {
                return@withContext BackupOperationResult.Failure(
                    ChronicleError.RestorationFailure(
                        "Early recovery only supports an empty journal. Existing records were not modified. Merge restoration arrives in Phase 6B.",
                    ),
                )
            }

            val workDir = File(stagingRootDir, "restore_work_${ChronicleId.random().value}").apply { mkdirs() }
            val plainZip = File(workDir, "decrypted.zip")
            val extractDir = File(workDir, "extracted")
            val writtenCoverFiles = mutableListOf<Pair<String, String?>>()

            try {
                val availableBytes = StatFs(stagingRootDir.absolutePath).availableBytes
                val requiredBytes = ResourceLimits.requiredStagingBytes(stagedArchiveFile.length())
                if (!ResourceLimits.hasSufficientStorage(availableBytes, requiredBytes)) {
                    return@withContext BackupOperationResult.Failure(
                        ChronicleError.InsufficientStorage(requiredBytes, availableBytes),
                    )
                }

                BufferedInputStream(stagedArchiveFile.inputStream()).use { encIn ->
                    BufferedOutputStream(plainZip.outputStream()).use { zipOut ->
                        StreamingChronicleContainer.decryptStream(encIn, zipOut, password)
                    }
                }

                val files = StreamingChronicleContainer.extractVerifiedZipToDir(plainZip, extractDir, profile)
                val manifest = verifyExtractedFiles(files)

                val spaces = json.decodeFromString<List<BackupSpaceDto>>(files.getValue("data/spaces.json").readText())
                val entries = json.decodeFromString<List<BackupEntryDto>>(files.getValue("data/entries.json").readText())
                val drafts = json.decodeFromString<List<BackupDraftDto>>(files.getValue("data/drafts.json").readText())
                val revisions = json.decodeFromString<List<BackupRevisionDto>>(files.getValue("data/revisions.json").readText())
                val chapters = json.decodeFromString<List<BackupChapterDto>>(files.getValue("data/chapters.json").readText())
                val collections = json.decodeFromString<List<BackupCollectionDto>>(files.getValue("data/collections.json").readText())
                val templates = json.decodeFromString<List<BackupTemplateDto>>(files.getValue("data/templates.json").readText())
                val templateVersions = json.decodeFromString<List<BackupTemplateVersionDto>>(files.getValue("data/template_versions.json").readText())
                val tags = json.decodeFromString<List<BackupTagDto>>(files.getValue("data/tags.json").readText())
                val categories = json.decodeFromString<List<BackupCategoryDto>>(files.getValue("data/categories.json").readText())
                val markers = json.decodeFromString<List<BackupDeletedMarkerDto>>(files.getValue("data/deleted_markers.json").readText())
                val attachments = json.decodeFromString<List<BackupAttachmentDto>>(files.getValue("data/attachments.json").readText())
                val relationships = json.decodeFromString<BackupRelationshipsDto>(files.getValue("data/relationships.json").readText())
                val prefsDto = files["settings/preferences.json"]?.let {
                    json.decodeFromString<BackupPreferencesDto>(it.readText())
                }
                val phase3Bundle = files["data/phase3_structured.json"]?.let {
                    json.decodeFromString<BackupPhase3BundleDto>(it.readText())
                }

                // Re-encrypt attachments under the destination device's DEK_MEDIA via bounded streaming
                val restoredAttachmentEntities = mutableListOf<AttachmentEntity>()
                for (att in attachments) {
                    val rawFile = files[att.archivePath]
                        ?: throw IllegalStateException("Missing attachment file in archive: ${att.archivePath}")
                    val imported = mediaStore.importRawOriginalFileForRestore(
                        mediaId = ChronicleId(att.id),
                        expectedSha256Hex = att.sha256Hex,
                        mimeType = att.mimeType,
                        mediaType = att.mediaType,
                        rawFile = rawFile,
                        originalFileName = att.originalFileName,
                    )
                    writtenCoverFiles += imported.encryptedFileName to imported.thumbnailFileName
                    restoredAttachmentEntities += AttachmentEntity(
                        id = imported.id.value,
                        mediaType = att.mediaType,
                        sha256Hex = imported.sha256Hex,
                        mimeType = imported.mimeType,
                        byteSize = imported.byteSize,
                        encryptedFileName = imported.encryptedFileName,
                        thumbnailFileName = imported.thumbnailFileName,
                        width = imported.width ?: att.width,
                        height = imported.height ?: att.height,
                        createdAtUtc = att.createdAtUtc,
                        originalFileName = att.originalFileName,
                        durationMs = att.durationMs,
                        sampleRateHz = att.sampleRateHz,
                        codec = att.codec,
                        transcriptText = att.transcriptText,
                        transcriptLanguage = att.transcriptLanguage,
                        transcriptStatus = att.transcriptStatus,
                        transcriptUpdatedAtUtc = att.transcriptUpdatedAtUtc,
                    )
                }

                database.withTransaction {
                    if (!isJournalEmpty()) {
                        throw IllegalStateException("Destination journal is no longer empty.")
                    }
                    database.spaceDao().insertAll(spaces.map {
                        JournalSpaceEntity(it.id, it.kind, it.name, it.description)
                    })
                    ChronicleMigrations.seedDefaultSpaces(database.openHelper.writableDatabase)

                    restoredAttachmentEntities.forEach { database.attachmentDao().upsert(it) }
                    database.categoryDao().insertAll(categories.map {
                        CategoryEntity(it.id, it.name, it.normalizedName, it.createdAtUtc)
                    })
                    database.tagDao().insertAll(tags.map {
                        TagEntity(it.id, it.name, it.normalizedName, it.createdAtUtc)
                    })
                    database.templateDao().insertAllTemplates(templates.map {
                        JournalTemplateEntity(it.id, it.name, it.defaultEntryType, it.latestVersion, it.createdAtUtc, it.updatedAtUtc)
                    })
                    database.templateDao().insertAllVersions(templateVersions.map {
                        TemplateVersionEntity(it.id, it.templateId, it.versionNumber, it.markdownContent, it.promptsJson, it.createdAtUtc)
                    })
                    chapters.forEach {
                        database.chapterDao().upsert(
                            ChapterEntity(
                                id = it.id, parentChapterId = it.parentChapterId, title = it.title,
                                description = it.description, coverAttachmentId = it.coverAttachmentId,
                                startDate = it.startDate, endDate = it.endDate,
                                createdAtUtc = it.createdAtUtc, updatedAtUtc = it.updatedAtUtc,
                            ),
                        )
                    }
                    collections.forEach {
                        database.collectionDao().upsert(
                            CollectionEntity(it.id, it.title, it.description, it.createdAtUtc, it.updatedAtUtc),
                        )
                    }
                    entries.forEach {
                        database.journalEntryDao().upsert(
                            JournalEntryEntity(
                                id = it.id, title = it.title, markdownBody = it.markdownBody,
                                entryType = it.entryType, spaceId = it.spaceId, occurredDate = it.occurredDate,
                                occurredTime = it.occurredTime, occurredZoneId = it.occurredZoneId,
                                createdAtUtc = it.createdAtUtc, updatedAtUtc = it.updatedAtUtc,
                                publishedAtUtc = it.publishedAtUtc, status = it.status,
                                templateId = it.templateId, templateVersion = it.templateVersion,
                                version = it.version, currentRevisionId = it.currentRevisionId,
                                isFavorite = it.isFavorite, isBookmarked = it.isBookmarked,
                                excludeFromMemories = it.excludeFromMemories,
                                categoryId = it.categoryId, archivedAtUtc = it.archivedAtUtc,
                                deletedAtUtc = it.deletedAtUtc, preTrashStatus = it.preTrashStatus,
                                isLocked = it.isLocked,
                            ),
                        )
                    }
                    database.revisionDao().insertAll(revisions.map {
                        EntryRevisionEntity(
                            id = it.id, entryId = it.entryId, parentRevisionId = it.parentRevisionId,
                            revisionNumber = it.revisionNumber, titleSnapshot = it.titleSnapshot,
                            markdownSnapshot = it.markdownSnapshot, entryTypeSnapshot = it.entryTypeSnapshot,
                            occurredDateSnapshot = it.occurredDateSnapshot,
                            occurredTimeSnapshot = it.occurredTimeSnapshot,
                            occurredZoneIdSnapshot = it.occurredZoneIdSnapshot,
                            isOriginalPublished = it.isOriginalPublished,
                            isMigratedBaseline = it.isMigratedBaseline, isPinned = it.isPinned,
                            hasExternalReference = it.hasExternalReference, createdAtUtc = it.createdAtUtc,
                        )
                    })
                    database.journalDraftDao().insertAll(drafts.map {
                        JournalDraftEntity(
                            id = it.id, entryId = it.entryId, title = it.title,
                            markdownBody = it.markdownBody, entryType = it.entryType, spaceId = it.spaceId,
                            occurredDate = it.occurredDate, occurredTime = it.occurredTime,
                            occurredZoneId = it.occurredZoneId, templateId = it.templateId,
                            templateVersion = it.templateVersion, updatedAtUtc = it.updatedAtUtc,
                        )
                    })
                    database.deletedEntryMarkerDao().upsertAll(markers.map {
                        DeletedEntryMarkerEntity(it.entryId, it.deletedAtUtc)
                    })
                    database.chapterDao().insertAllCrossRefs(relationships.entryChapters.map {
                        EntryChapterCrossRef(it.entryId, it.targetId)
                    })
                    database.collectionDao().insertAllCrossRefs(relationships.entryCollections.map {
                        EntryCollectionCrossRef(it.entryId, it.targetId)
                    })
                    database.tagDao().insertAllCrossRefs(relationships.entryTags.map {
                        EntryTagCrossRef(it.entryId, it.targetId)
                    })
                    database.entryAttachmentDao().insertAllEntryRefs(relationships.entryAttachments.map {
                        EntryAttachmentCrossRef(it.ownerId, it.attachmentId, it.sortOrder, it.caption, it.displayLabel, it.createdAtUtc)
                    })
                    database.entryAttachmentDao().insertAllDraftRefs(relationships.draftAttachments.map {
                        DraftAttachmentCrossRef(it.ownerId, it.attachmentId, it.sortOrder, it.caption, it.displayLabel, it.createdAtUtc)
                    })
                    database.entryAttachmentDao().insertAllRevisionRefs(relationships.revisionAttachments.map {
                        RevisionAttachmentRefEntity(it.ownerId, it.attachmentId, it.sortOrder, it.caption, it.displayLabel)
                    })
                    database.audioBookmarkDao().insertAll(relationships.audioBookmarks.map {
                        AudioBookmarkEntity(it.id, it.attachmentId, it.positionMs, it.label, it.createdAtUtc)
                    })
                    database.locationDao().insertAllEntryLocations(relationships.entryLocations.map {
                        EntryLocationEntity(it.ownerId, it.latitude, it.longitude, it.accuracyMeters, it.placeName, it.source, it.capturedAtUtc)
                    })
                    database.locationDao().insertAllDraftLocations(relationships.draftLocations.map {
                        DraftLocationEntity(it.ownerId, it.latitude, it.longitude, it.accuracyMeters, it.placeName, it.source, it.capturedAtUtc)
                    })
                    phase3Bundle?.let { p3 ->
                        database.reflectionDao().insertAll(p3.reflections.map {
                            ReflectionMetadataEntity(
                                it.entryId, it.reflectionKind, it.periodStartDate, it.periodEndDate,
                                it.systemTemplateId, it.templateTitleSnapshot, it.referencedEntryIdsJson,
                                it.isCompleted, it.createdAtUtc, it.updatedAtUtc,
                            )
                        })
                        database.lessonDao().insertAll(p3.lessons.map {
                            LessonEntity(
                                it.id, it.title, it.description, it.contextText, it.practicalTakeaway,
                                it.sourceEntryId, it.sourceRevisionId, it.sourceExcerpt, it.categoryId,
                                it.spaceId, it.isFavorite, it.createdAtUtc, it.updatedAtUtc,
                            )
                        })
                        database.lessonDao().insertAllTagRefs(p3.lessonTags.map {
                            LessonTagCrossRef(it.entryId, it.targetId)
                        })
                        database.decisionDao().insertAll(p3.decisions.map {
                            DecisionEntity(
                                it.id, it.entryId, it.title, it.decisionDate, it.contextStatement,
                                it.alternativesJson, it.chosenOption, it.rationale, it.assumptions,
                                it.expectedOutcome, it.risks, it.confidenceLevel, it.status,
                                it.categoryId, it.spaceId, it.createdAtUtc, it.updatedAtUtc,
                            )
                        })
                        database.decisionDao().insertAllReviews(p3.decisionReviews.map {
                            DecisionReviewEntity(
                                it.id, it.decisionId, it.scheduledDate, it.completedDate, it.status,
                                it.observedOutcome, it.outcomeComparison, it.assumptionsOutcome,
                                it.lessonsLearned, it.decisionRemainsAppropriate, it.followUpAction,
                                it.sourceEntryIdsJson, it.createdAtUtc, it.updatedAtUtc,
                            )
                        })
                        database.decisionDao().insertAllTagRefs(p3.decisionTags.map {
                            DecisionTagCrossRef(it.entryId, it.targetId)
                        })
                        database.futureLetterDao().insertAll(p3.futureLetters.map {
                            FutureLetterEntity(
                                it.id, it.entryId, it.titleSnapshot, it.writtenDate, it.revealDate,
                                it.spaceId, it.status, it.openedAtUtc, it.openedEarly, it.followUpNote,
                                it.createdAtUtc, it.updatedAtUtc,
                            )
                        })
                        database.reminderDao().insertAll(p3.localReminders.map {
                            LocalReminderEntity(
                                it.id, it.kind, it.targetId, it.triggerDate, it.status,
                                it.workName, it.createdAtUtc, it.updatedAtUtc,
                            )
                        })
                    }
                    database.journalEntryDao().rebuildFtsIndex()
                }

                // Reconcile restored reminders & due future letters without replaying completed notifications
                reminderScheduler?.reconcileAll()
                searchAndAnalyticsRepository?.rebuildSearchIndex()

                prefsDto?.let { p ->
                    runCatching { ThemeMode.valueOf(p.themeMode) }.getOrNull()?.let {
                        preferencesRepository.setThemeMode(it)
                    }
                    preferencesRepository.setDynamicColorEnabled(p.dynamicColorEnabled)
                    runCatching { EditorMode.valueOf(p.defaultEditorMode) }.getOrNull()?.let {
                        preferencesRepository.setDefaultEditorMode(it)
                    }
                    preferencesRepository.setTrashRetentionDays(p.trashRetentionDays)
                    runCatching { SpaceFilter.valueOf(p.selectedSpaceFilter) }.getOrNull()?.let {
                        preferencesRepository.setSelectedSpaceFilter(it)
                    }
                    preferencesRepository.setLocationTaggingEnabled(p.locationTaggingEnabled)
                    preferencesRepository.setPreferPreciseLocation(p.preferPreciseLocation)
                    preferencesRepository.setDefaultPlaybackSpeed(p.defaultPlaybackSpeed)
                    preferencesRepository.setPreferredTranscriptionLanguage(p.preferredTranscriptionLanguage)
                    preferencesRepository.setMemoriesEnabled(p.memoriesEnabled)
                }

                BackupOperationResult.Success(
                    BackupSummary(
                        archiveUuid = manifest.archiveUuid,
                        entryCount = entries.size,
                        draftCount = drafts.size,
                        revisionCount = revisions.size,
                        chapterCount = chapters.size,
                        collectionCount = collections.size,
                        attachmentCount = restoredAttachmentEntities.size,
                        archiveByteSize = stagedArchiveFile.length(),
                    ),
                )
            } catch (_: AEADBadTagException) {
                writtenCoverFiles.forEach { (enc, thumb) -> mediaStore.deleteFiles(enc, thumb) }
                BackupOperationResult.Failure(
                    ChronicleError.CryptographicFailure("Incorrect password or corrupted backup archive."),
                )
            } catch (e: Throwable) {
                writtenCoverFiles.forEach { (enc, thumb) -> mediaStore.deleteFiles(enc, thumb) }
                BackupOperationResult.Failure(
                    ChronicleError.RestorationFailure(e.message ?: "Restoration failed cleanly without altering existing data."),
                )
            } finally {
                workDir.deleteRecursively()
                stagedArchiveFile.delete()
            }
        }
    }

    private fun verifyEncryptedArchive(
        encryptedFile: File,
        password: CharArray,
        profile: ResourceLimits.ArchiveResourceProfile,
    ): ChronicleManifest {
        val verifyDir = File(stagingRootDir, "verify_${ChronicleId.random().value}").apply { mkdirs() }
        val plainZip = File(verifyDir, "verify.zip")
        val extractDir = File(verifyDir, "extracted")
        try {
            BufferedInputStream(encryptedFile.inputStream()).use { encIn ->
                BufferedOutputStream(plainZip.outputStream()).use { zipOut ->
                    StreamingChronicleContainer.decryptStream(encIn, zipOut, password)
                }
            }
            val files = StreamingChronicleContainer.extractVerifiedZipToDir(plainZip, extractDir, profile)
            return verifyExtractedFiles(files)
        } finally {
            verifyDir.deleteRecursively()
        }
    }

    private fun verifyExtractedFiles(files: Map<String, File>): ChronicleManifest {
        val manifestFile = files["manifest.json"]
            ?: throw IllegalArgumentException("Missing manifest.json in archive.")
        val manifest = json.decodeFromString<ChronicleManifest>(manifestFile.readText())
        require(manifest.minimumReaderVersion <= StreamingChronicleContainer.CONTAINER_FORMAT_VERSION.toInt()) {
            "Archive requires a newer version of Chronicle (reader v${manifest.minimumReaderVersion})."
        }

        val checksumsFile = files["integrity/checksums.json"]
            ?: throw IllegalArgumentException("Missing integrity/checksums.json in archive.")
        val checksums = json.decodeFromString<Map<String, String>>(checksumsFile.readText())

        for ((path, expectedSha) in checksums) {
            val file = files[path]
                ?: throw IllegalArgumentException("Archive missing expected file: $path")
            val actualSha = sha256FileHex(file)
            require(actualSha.equals(expectedSha, ignoreCase = true)) {
                "Integrity checksum mismatch for $path"
            }
        }
        return manifest
    }

    private fun sha256FileHex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(ResourceLimits.STREAM_BUFFER_BYTES)
        BufferedInputStream(file.inputStream()).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private data class SnapshotData(
        val spaces: List<JournalSpaceEntity>,
        val entries: List<JournalEntryEntity>,
        val drafts: List<JournalDraftEntity>,
        val revisions: List<EntryRevisionEntity>,
        val chapters: List<ChapterEntity>,
        val collections: List<CollectionEntity>,
        val templates: List<JournalTemplateEntity>,
        val templateVersions: List<TemplateVersionEntity>,
        val tags: List<TagEntity>,
        val categories: List<CategoryEntity>,
        val deletedMarkers: List<DeletedEntryMarkerEntity>,
        val attachments: List<AttachmentEntity>,
        val entryChapters: List<EntryChapterCrossRef>,
        val entryCollections: List<EntryCollectionCrossRef>,
        val entryTags: List<EntryTagCrossRef>,
        val entryAttachments: List<EntryAttachmentCrossRef>,
        val draftAttachments: List<DraftAttachmentCrossRef>,
        val revisionAttachments: List<RevisionAttachmentRefEntity>,
        val audioBookmarks: List<AudioBookmarkEntity>,
        val entryLocations: List<EntryLocationEntity>,
        val draftLocations: List<DraftLocationEntity>,
        val reflections: List<ReflectionMetadataEntity>,
        val lessons: List<LessonEntity>,
        val lessonTags: List<LessonTagCrossRef>,
        val decisions: List<DecisionEntity>,
        val decisionReviews: List<DecisionReviewEntity>,
        val decisionTags: List<DecisionTagCrossRef>,
        val futureLetters: List<FutureLetterEntity>,
        val localReminders: List<LocalReminderEntity>,
    )
}
