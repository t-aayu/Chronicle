package com.chronicle.journal.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "journal_spaces",
)
data class JournalSpaceEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val name: String,
    val description: String,
) {
    companion object {
        const val PERSONAL_ID = "personal"
        const val PROFESSIONAL_ID = "professional"
    }
}

@Entity(
    tableName = "attachments",
    indices = [
        Index(value = ["sha256Hex"]),
    ],
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val mediaType: String,
    val sha256Hex: String,
    val mimeType: String,
    val byteSize: Long,
    val encryptedFileName: String,
    val thumbnailFileName: String?,
    val width: Int?,
    val height: Int?,
    val createdAtUtc: Long,
    val originalFileName: String? = null,
    val durationMs: Long? = null,
    val sampleRateHz: Int? = null,
    val codec: String? = null,
    val transcriptText: String? = null,
    val transcriptLanguage: String? = null,
    val transcriptStatus: String? = null,
    val transcriptUpdatedAtUtc: Long? = null,
)

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["id"],
            childColumns = ["parentChapterId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = AttachmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["coverAttachmentId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["parentChapterId"]),
        Index(value = ["coverAttachmentId"]),
        Index(value = ["startDate", "endDate"]),
    ],
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val parentChapterId: String?,
    val title: String,
    val description: String,
    val coverAttachmentId: String?,
    val startDate: String,
    val endDate: String?,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Entity(
    tableName = "collections",
    indices = [
        Index(value = ["updatedAtUtc"]),
    ],
)
data class CollectionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Entity(
    tableName = "journal_entries",
    indices = [
        Index(value = ["status", "occurredDate", "occurredTime"]),
        Index(value = ["updatedAtUtc"]),
        Index(value = ["templateId"]),
        Index(value = ["isFavorite", "status"]),
        Index(value = ["isBookmarked", "status"]),
        Index(value = ["categoryId"]),
        Index(value = ["deletedAtUtc"]),
        Index(value = ["spaceId", "status"]),
        Index(value = ["entryType", "status", "occurredDate"]),
        Index(value = ["publishedAtUtc"]),
    ],
)
data class JournalEntryEntity(
    @PrimaryKey val id: String,
    val title: String?,
    val markdownBody: String,
    val entryType: String,
    val spaceId: String = DEFAULT_PERSONAL_SPACE_ID,
    val occurredDate: String,
    val occurredTime: String?,
    val occurredZoneId: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val publishedAtUtc: Long?,
    val status: String,
    val templateId: String?,
    val templateVersion: Int?,
    val version: Long = 1L,
    val currentRevisionId: String? = null,
    val isFavorite: Boolean = false,
    val isBookmarked: Boolean = false,
    val categoryId: String? = null,
    val archivedAtUtc: Long? = null,
    val deletedAtUtc: Long? = null,
    val preTrashStatus: String? = null,
    val isLocked: Boolean = false,
    val excludeFromMemories: Boolean = false,
) {
    companion object {
        const val DEFAULT_PERSONAL_SPACE_ID = "personal"
    }
}

@Fts4(
    contentEntity = JournalEntryEntity::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
)
@Entity(tableName = "journal_entries_fts")
data class JournalEntryFtsEntity(
    val title: String?,
    val markdownBody: String,
)

@Fts4(tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "chronicle_search_fts")
data class ChronicleSearchFtsEntity(
    val recordId: String,
    val recordKind: String,
    val spaceId: String,
    val occurredDate: String,
    val titleText: String,
    val bodyText: String,
    val metadataText: String,
)

@Entity(
    tableName = "entry_chapter_cross_ref",
    primaryKeys = ["entryId", "chapterId"],
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["id"],
            childColumns = ["chapterId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["chapterId"]),
    ],
)
data class EntryChapterCrossRef(
    val entryId: String,
    val chapterId: String,
)

@Entity(
    tableName = "entry_collection_cross_ref",
    primaryKeys = ["entryId", "collectionId"],
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["collectionId"]),
    ],
)
data class EntryCollectionCrossRef(
    val entryId: String,
    val collectionId: String,
)

@Entity(
    tableName = "entry_revisions",
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["entryId", "revisionNumber"], unique = true),
        Index(value = ["entryId", "createdAtUtc"]),
    ],
)
data class EntryRevisionEntity(
    @PrimaryKey val id: String,
    val entryId: String,
    val parentRevisionId: String?,
    val revisionNumber: Int,
    val titleSnapshot: String?,
    val markdownSnapshot: String,
    val entryTypeSnapshot: String,
    val occurredDateSnapshot: String,
    val occurredTimeSnapshot: String?,
    val occurredZoneIdSnapshot: String,
    val isOriginalPublished: Boolean,
    val isMigratedBaseline: Boolean,
    val isPinned: Boolean,
    val hasExternalReference: Boolean = false,
    val createdAtUtc: Long,
)

@Entity(
    tableName = "tags",
    indices = [
        Index(value = ["normalizedName"], unique = true),
    ],
)
data class TagEntity(
    @PrimaryKey val id: String,
    val name: String,
    val normalizedName: String,
    val createdAtUtc: Long,
)

@Entity(
    tableName = "entry_tag_cross_ref",
    primaryKeys = ["entryId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["tagId"]),
    ],
)
data class EntryTagCrossRef(
    val entryId: String,
    val tagId: String,
)

@Entity(
    tableName = "categories",
    indices = [
        Index(value = ["normalizedName"], unique = true),
    ],
)
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val normalizedName: String,
    val createdAtUtc: Long,
)

@Entity(tableName = "deleted_entry_markers")
data class DeletedEntryMarkerEntity(
    @PrimaryKey val entryId: String,
    val deletedAtUtc: Long,
)

@Entity(
    tableName = "journal_drafts",
    indices = [
        Index(value = ["entryId"], unique = true),
        Index(value = ["updatedAtUtc"]),
    ],
)
data class JournalDraftEntity(
    @PrimaryKey val id: String,
    val entryId: String?,
    val title: String?,
    val markdownBody: String,
    val entryType: String,
    val spaceId: String = JournalEntryEntity.DEFAULT_PERSONAL_SPACE_ID,
    val occurredDate: String,
    val occurredTime: String?,
    val occurredZoneId: String,
    val templateId: String?,
    val templateVersion: Int?,
    val updatedAtUtc: Long,
)

@Entity(
    tableName = "journal_templates",
    indices = [
        Index(value = ["name"], unique = true),
    ],
)
data class JournalTemplateEntity(
    @PrimaryKey val id: String,
    val name: String,
    val defaultEntryType: String,
    val latestVersion: Int,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Entity(
    tableName = "template_versions",
    foreignKeys = [
        ForeignKey(
            entity = JournalTemplateEntity::class,
            parentColumns = ["id"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["templateId", "versionNumber"], unique = true),
    ],
)
data class TemplateVersionEntity(
    @PrimaryKey val id: String,
    val templateId: String,
    val versionNumber: Int,
    val markdownContent: String,
    val promptsJson: String,
    val createdAtUtc: Long,
)

@Entity(
    tableName = "entry_attachment_cross_ref",
    primaryKeys = ["entryId", "attachmentId"],
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AttachmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["attachmentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["attachmentId"]),
        Index(value = ["entryId", "sortOrder"]),
    ],
)
data class EntryAttachmentCrossRef(
    val entryId: String,
    val attachmentId: String,
    val sortOrder: Int,
    val caption: String?,
    val displayLabel: String?,
    val createdAtUtc: Long,
)

@Entity(
    tableName = "draft_attachment_cross_ref",
    primaryKeys = ["draftId", "attachmentId"],
    foreignKeys = [
        ForeignKey(
            entity = JournalDraftEntity::class,
            parentColumns = ["id"],
            childColumns = ["draftId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AttachmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["attachmentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["attachmentId"]),
        Index(value = ["draftId", "sortOrder"]),
    ],
)
data class DraftAttachmentCrossRef(
    val draftId: String,
    val attachmentId: String,
    val sortOrder: Int,
    val caption: String?,
    val displayLabel: String?,
    val createdAtUtc: Long,
)

@Entity(
    tableName = "revision_attachment_refs",
    primaryKeys = ["revisionId", "attachmentId"],
    foreignKeys = [
        ForeignKey(
            entity = EntryRevisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["revisionId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = AttachmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["attachmentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["attachmentId"]),
        Index(value = ["revisionId", "sortOrder"]),
    ],
)
data class RevisionAttachmentRefEntity(
    val revisionId: String,
    val attachmentId: String,
    val sortOrder: Int,
    val caption: String?,
    val displayLabel: String?,
)

@Entity(
    tableName = "audio_bookmarks",
    foreignKeys = [
        ForeignKey(
            entity = AttachmentEntity::class,
            parentColumns = ["id"],
            childColumns = ["attachmentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["attachmentId", "positionMs"]),
    ],
)
data class AudioBookmarkEntity(
    @PrimaryKey val id: String,
    val attachmentId: String,
    val positionMs: Long,
    val label: String?,
    val createdAtUtc: Long,
)

@Entity(
    tableName = "entry_locations",
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class EntryLocationEntity(
    @PrimaryKey val entryId: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val placeName: String?,
    val source: String,
    val capturedAtUtc: Long,
)

@Entity(
    tableName = "draft_locations",
    foreignKeys = [
        ForeignKey(
            entity = JournalDraftEntity::class,
            parentColumns = ["id"],
            childColumns = ["draftId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class DraftLocationEntity(
    @PrimaryKey val draftId: String,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float?,
    val placeName: String?,
    val source: String,
    val capturedAtUtc: Long,
)

@Entity(
    tableName = "reflection_metadata",
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["reflectionKind", "periodStartDate"]),
        Index(value = ["isCompleted"]),
    ],
)
data class ReflectionMetadataEntity(
    @PrimaryKey val entryId: String,
    val reflectionKind: String,
    val periodStartDate: String,
    val periodEndDate: String,
    val systemTemplateId: String?,
    val templateTitleSnapshot: String?,
    val referencedEntryIdsJson: String,
    val isCompleted: Boolean,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Entity(
    tableName = "lessons",
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceEntryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["sourceEntryId"]),
        Index(value = ["categoryId"]),
        Index(value = ["spaceId", "updatedAtUtc"]),
    ],
)
data class LessonEntity(
    @PrimaryKey val id: String,
    val title: String,
    val description: String,
    val contextText: String?,
    val practicalTakeaway: String?,
    val sourceEntryId: String?,
    val sourceRevisionId: String?,
    val sourceExcerpt: String?,
    val categoryId: String?,
    val spaceId: String,
    val isFavorite: Boolean,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Entity(
    tableName = "lesson_tag_cross_ref",
    primaryKeys = ["lessonId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = LessonEntity::class,
            parentColumns = ["id"],
            childColumns = ["lessonId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["tagId"]),
    ],
)
data class LessonTagCrossRef(
    val lessonId: String,
    val tagId: String,
)

@Entity(
    tableName = "decisions",
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["entryId"]),
        Index(value = ["status", "decisionDate"]),
        Index(value = ["categoryId"]),
    ],
)
data class DecisionEntity(
    @PrimaryKey val id: String,
    val entryId: String?,
    val title: String,
    val decisionDate: String,
    val contextStatement: String,
    val alternativesJson: String,
    val chosenOption: String,
    val rationale: String,
    val assumptions: String?,
    val expectedOutcome: String?,
    val risks: String?,
    val confidenceLevel: Int?,
    val status: String,
    val categoryId: String?,
    val spaceId: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Entity(
    tableName = "decision_reviews",
    foreignKeys = [
        ForeignKey(
            entity = DecisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["decisionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["decisionId", "scheduledDate"]),
        Index(value = ["status", "scheduledDate"]),
    ],
)
data class DecisionReviewEntity(
    @PrimaryKey val id: String,
    val decisionId: String,
    val scheduledDate: String,
    val completedDate: String?,
    val status: String,
    val observedOutcome: String?,
    val outcomeComparison: String?,
    val assumptionsOutcome: String?,
    val lessonsLearned: String?,
    val decisionRemainsAppropriate: Boolean?,
    val followUpAction: String?,
    val sourceEntryIdsJson: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Entity(
    tableName = "decision_tag_cross_ref",
    primaryKeys = ["decisionId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = DecisionEntity::class,
            parentColumns = ["id"],
            childColumns = ["decisionId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["tagId"]),
    ],
)
data class DecisionTagCrossRef(
    val decisionId: String,
    val tagId: String,
)

@Entity(
    tableName = "future_letters",
    foreignKeys = [
        ForeignKey(
            entity = JournalEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["entryId"], unique = true),
        Index(value = ["status", "revealDate"]),
    ],
)
data class FutureLetterEntity(
    @PrimaryKey val id: String,
    val entryId: String,
    val titleSnapshot: String?,
    val writtenDate: String,
    val revealDate: String,
    val spaceId: String,
    val status: String,
    val openedAtUtc: Long?,
    val openedEarly: Boolean,
    val followUpNote: String?,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Entity(
    tableName = "local_reminders",
    indices = [
        Index(value = ["targetId"], unique = true),
        Index(value = ["status", "triggerDate"]),
    ],
)
data class LocalReminderEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val targetId: String,
    val triggerDate: String,
    val status: String,
    val workName: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)
