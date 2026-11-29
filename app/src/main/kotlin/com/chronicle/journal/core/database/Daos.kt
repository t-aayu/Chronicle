package com.chronicle.journal.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Dao
interface SpaceDao {
    @Query("SELECT * FROM journal_spaces ORDER BY CASE WHEN id = 'personal' THEN 0 ELSE 1 END, name ASC")
    fun observeSpaces(): Flow<List<JournalSpaceEntity>>

    @Query("SELECT * FROM journal_spaces")
    suspend fun getAll(): List<JournalSpaceEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(spaces: List<JournalSpaceEntity>)
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AttachmentEntity?

    @Query("SELECT * FROM attachments")
    suspend fun getAll(): List<AttachmentEntity>

    @Upsert
    suspend fun upsert(attachment: AttachmentEntity)

    @Query("DELETE FROM attachments WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT COUNT(*) FROM chapters WHERE coverAttachmentId = :attachmentId")
    suspend fun countChapterCoverRefs(attachmentId: String): Int

    @Query(
        """
        SELECT (
            (SELECT COUNT(*) FROM chapters WHERE coverAttachmentId = :attachmentId) +
            (SELECT COUNT(*) FROM entry_attachment_cross_ref WHERE attachmentId = :attachmentId) +
            (SELECT COUNT(*) FROM draft_attachment_cross_ref WHERE attachmentId = :attachmentId) +
            (SELECT COUNT(*) FROM revision_attachment_refs WHERE attachmentId = :attachmentId)
        )
        """,
    )
    suspend fun countAllReferences(attachmentId: String): Int

    @Query(
        """
        SELECT * FROM attachments
        WHERE id NOT IN (SELECT coverAttachmentId FROM chapters WHERE coverAttachmentId IS NOT NULL)
          AND id NOT IN (SELECT attachmentId FROM entry_attachment_cross_ref)
          AND id NOT IN (SELECT attachmentId FROM draft_attachment_cross_ref)
          AND id NOT IN (SELECT attachmentId FROM revision_attachment_refs)
        """,
    )
    suspend fun getUnreferencedAttachments(): List<AttachmentEntity>

    @Query(
        """
        UPDATE attachments
        SET transcriptText = :text,
            transcriptLanguage = :language,
            transcriptStatus = :status,
            transcriptUpdatedAtUtc = :updatedAtUtc
        WHERE id = :attachmentId
        """,
    )
    suspend fun updateTranscript(
        attachmentId: String,
        text: String?,
        language: String?,
        status: String?,
        updatedAtUtc: Long?,
    )
}

data class ChapterWithCountRow(
    val id: String,
    val parentChapterId: String?,
    val title: String,
    val description: String,
    val coverAttachmentId: String?,
    val startDate: String,
    val endDate: String?,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val entryCount: Int,
)

@Dao
interface ChapterDao {
    @Query(
        """
        SELECT c.id, c.parentChapterId, c.title, c.description, c.coverAttachmentId,
               c.startDate, c.endDate, c.createdAtUtc, c.updatedAtUtc,
               COUNT(CASE WHEN je.status IN ('PUBLISHED', 'ARCHIVED') THEN 1 END) AS entryCount
        FROM chapters c
        LEFT JOIN entry_chapter_cross_ref ref ON c.id = ref.chapterId
        LEFT JOIN journal_entries je ON ref.entryId = je.id
        GROUP BY c.id
        ORDER BY c.startDate DESC, c.title COLLATE NOCASE ASC
        """,
    )
    fun observeAllWithCounts(): Flow<List<ChapterWithCountRow>>

    @Query(
        """
        SELECT c.* FROM chapters c
        INNER JOIN entry_chapter_cross_ref ref ON c.id = ref.chapterId
        WHERE ref.entryId = :entryId
        ORDER BY c.startDate DESC, c.title COLLATE NOCASE ASC
        """,
    )
    fun observeChaptersForEntry(entryId: String): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE id = :chapterId LIMIT 1")
    fun observeById(chapterId: String): Flow<ChapterEntity?>

    @Query("SELECT * FROM chapters WHERE id = :chapterId LIMIT 1")
    suspend fun getById(chapterId: String): ChapterEntity?

    @Query("SELECT * FROM chapters")
    suspend fun getAll(): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE parentChapterId = :parentId ORDER BY startDate DESC, title COLLATE NOCASE ASC")
    fun observeChildren(parentId: String): Flow<List<ChapterEntity>>

    @Query("SELECT id, parentChapterId FROM chapters")
    suspend fun getAllParentLinks(): List<ChapterParentLink>

    @Upsert
    suspend fun upsert(chapter: ChapterEntity)

    @Query("UPDATE chapters SET parentChapterId = :newParentId WHERE parentChapterId = :oldParentId")
    suspend fun reparentChildren(oldParentId: String, newParentId: String?)

    @Query("DELETE FROM chapters WHERE id = :chapterId")
    suspend fun deleteById(chapterId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addEntryChapterRef(ref: EntryChapterCrossRef)

    @Query("DELETE FROM entry_chapter_cross_ref WHERE entryId = :entryId AND chapterId = :chapterId")
    suspend fun removeEntryChapterRef(entryId: String, chapterId: String)

    @Query("SELECT * FROM entry_chapter_cross_ref")
    suspend fun getAllCrossRefs(): List<EntryChapterCrossRef>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllCrossRefs(refs: List<EntryChapterCrossRef>)
}

data class ChapterParentLink(
    val id: String,
    val parentChapterId: String?,
)

data class CollectionWithCountRow(
    val id: String,
    val title: String,
    val description: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val entryCount: Int,
)

@Dao
interface CollectionDao {
    @Query(
        """
        SELECT col.id, col.title, col.description, col.createdAtUtc, col.updatedAtUtc,
               COUNT(CASE WHEN je.status IN ('PUBLISHED', 'ARCHIVED') THEN 1 END) AS entryCount
        FROM collections col
        LEFT JOIN entry_collection_cross_ref ref ON col.id = ref.collectionId
        LEFT JOIN journal_entries je ON ref.entryId = je.id
        GROUP BY col.id
        ORDER BY col.updatedAtUtc DESC, col.title COLLATE NOCASE ASC
        """,
    )
    fun observeAllWithCounts(): Flow<List<CollectionWithCountRow>>

    @Query(
        """
        SELECT col.* FROM collections col
        INNER JOIN entry_collection_cross_ref ref ON col.id = ref.collectionId
        WHERE ref.entryId = :entryId
        ORDER BY col.title COLLATE NOCASE ASC
        """,
    )
    fun observeCollectionsForEntry(entryId: String): Flow<List<CollectionEntity>>

    @Query("SELECT * FROM collections WHERE id = :collectionId LIMIT 1")
    suspend fun getById(collectionId: String): CollectionEntity?

    @Query("SELECT * FROM collections")
    suspend fun getAll(): List<CollectionEntity>

    @Upsert
    suspend fun upsert(collection: CollectionEntity)

    @Query("DELETE FROM collections WHERE id = :collectionId")
    suspend fun deleteById(collectionId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addEntryCollectionRef(ref: EntryCollectionCrossRef)

    @Query("DELETE FROM entry_collection_cross_ref WHERE entryId = :entryId AND collectionId = :collectionId")
    suspend fun removeEntryCollectionRef(entryId: String, collectionId: String)

    @Query("SELECT * FROM entry_collection_cross_ref")
    suspend fun getAllCrossRefs(): List<EntryCollectionCrossRef>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllCrossRefs(refs: List<EntryCollectionCrossRef>)
}

@Dao
interface JournalEntryDao {
    @Query(
        """
        SELECT * FROM journal_entries
        WHERE status = 'PUBLISHED' AND (:spaceId IS NULL OR spaceId = :spaceId)
          AND NOT EXISTS (SELECT 1 FROM future_letters fl WHERE fl.entryId = journal_entries.id AND fl.status = 'SEALED')
        ORDER BY occurredDate DESC, COALESCE(occurredTime, '') DESC, createdAtUtc DESC, id DESC
        LIMIT :limit
        """,
    )
    fun observeRecentPublished(limit: Int, spaceId: String? = null): Flow<List<JournalEntryEntity>>

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE status = 'PUBLISHED' AND (:spaceId IS NULL OR spaceId = :spaceId)
          AND NOT EXISTS (SELECT 1 FROM future_letters fl WHERE fl.entryId = journal_entries.id AND fl.status = 'SEALED')
        ORDER BY occurredDate DESC, COALESCE(occurredTime, '') DESC, createdAtUtc DESC, id DESC
        """,
    )
    fun observeAllPublished(spaceId: String? = null): Flow<List<JournalEntryEntity>>

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE status IN ('PUBLISHED', 'ARCHIVED')
          AND occurredDate >= :startDate AND occurredDate <= :endDate
          AND NOT EXISTS (SELECT 1 FROM future_letters fl WHERE fl.entryId = journal_entries.id AND fl.status = 'SEALED')
        ORDER BY occurredDate DESC, COALESCE(occurredTime, '') DESC, createdAtUtc DESC
        LIMIT :limit
        """,
    )
    suspend fun getPublishedInDateRange(startDate: String, endDate: String, limit: Int = 50): List<JournalEntryEntity>

    @Query(
        """
        SELECT COUNT(*) FROM journal_entries
        WHERE status IN ('PUBLISHED', 'ARCHIVED')
          AND occurredDate = :date
          AND NOT EXISTS (SELECT 1 FROM future_letters fl WHERE fl.entryId = journal_entries.id AND fl.status = 'SEALED')
        """,
    )
    fun observeCountOnDate(date: String): Flow<Int>

    @Query(
        """
        SELECT journal_entries.* FROM journal_entries
        INNER JOIN entry_chapter_cross_ref ref ON journal_entries.id = ref.entryId
        WHERE ref.chapterId = :chapterId AND journal_entries.status IN ('PUBLISHED', 'ARCHIVED')
        ORDER BY journal_entries.occurredDate DESC, COALESCE(journal_entries.occurredTime, '') DESC, journal_entries.createdAtUtc DESC, journal_entries.id DESC
        """,
    )
    fun observeByChapter(chapterId: String): Flow<List<JournalEntryEntity>>

    @Query(
        """
        SELECT journal_entries.* FROM journal_entries
        INNER JOIN entry_collection_cross_ref ref ON journal_entries.id = ref.entryId
        WHERE ref.collectionId = :collectionId AND journal_entries.status IN ('PUBLISHED', 'ARCHIVED')
        ORDER BY journal_entries.occurredDate DESC, COALESCE(journal_entries.occurredTime, '') DESC, journal_entries.createdAtUtc DESC, journal_entries.id DESC
        """,
    )
    fun observeByCollection(collectionId: String): Flow<List<JournalEntryEntity>>

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE status = 'ARCHIVED'
        ORDER BY archivedAtUtc DESC, occurredDate DESC, id DESC
        """,
    )
    fun observeArchived(): Flow<List<JournalEntryEntity>>

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE status = 'TRASHED'
        ORDER BY deletedAtUtc DESC, id DESC
        """,
    )
    fun observeTrashed(): Flow<List<JournalEntryEntity>>

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE isFavorite = 1 AND status IN ('PUBLISHED', 'ARCHIVED')
        ORDER BY occurredDate DESC, COALESCE(occurredTime, '') DESC, createdAtUtc DESC, id DESC
        """,
    )
    fun observeFavorites(): Flow<List<JournalEntryEntity>>

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE isBookmarked = 1 AND status IN ('PUBLISHED', 'ARCHIVED')
        ORDER BY occurredDate DESC, COALESCE(occurredTime, '') DESC, createdAtUtc DESC, id DESC
        """,
    )
    fun observeBookmarks(): Flow<List<JournalEntryEntity>>

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE categoryId = :categoryId AND status IN ('PUBLISHED', 'ARCHIVED')
        ORDER BY occurredDate DESC, COALESCE(occurredTime, '') DESC, createdAtUtc DESC, id DESC
        """,
    )
    fun observeByCategory(categoryId: String): Flow<List<JournalEntryEntity>>

    @Query(
        """
        SELECT journal_entries.* FROM journal_entries
        INNER JOIN entry_tag_cross_ref ON journal_entries.id = entry_tag_cross_ref.entryId
        WHERE entry_tag_cross_ref.tagId = :tagId AND journal_entries.status IN ('PUBLISHED', 'ARCHIVED')
        ORDER BY journal_entries.occurredDate DESC, COALESCE(journal_entries.occurredTime, '') DESC, journal_entries.createdAtUtc DESC
        """,
    )
    fun observeByTag(tagId: String): Flow<List<JournalEntryEntity>>

    @Query("SELECT * FROM journal_entries WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): JournalEntryEntity?

    @Query("SELECT * FROM journal_entries WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<JournalEntryEntity?>

    @Query("SELECT * FROM journal_entries")
    suspend fun getAll(): List<JournalEntryEntity>

    @Query("SELECT COUNT(*) FROM journal_entries")
    suspend fun countAll(): Int

    @Query("SELECT COUNT(*) FROM journal_entries WHERE status = 'PUBLISHED'")
    suspend fun countPublished(): Int

    @Query("SELECT COUNT(*) FROM journal_entries WHERE status = 'TRASHED'")
    suspend fun countTrashed(): Int

    @Query("SELECT COUNT(*) FROM journal_entries WHERE status = 'TRASHED' AND deletedAtUtc IS NOT NULL AND deletedAtUtc <= :cutoffUtc")
    suspend fun countTrashedBefore(cutoffUtc: Long): Int

    @Query("SELECT id FROM journal_entries WHERE status = 'TRASHED' AND deletedAtUtc IS NOT NULL AND deletedAtUtc <= :cutoffUtc")
    suspend fun getExpiredTrashedIds(cutoffUtc: Long): List<String>

    @Query("SELECT id FROM journal_entries WHERE status = 'TRASHED'")
    suspend fun getAllTrashedIds(): List<String>

    @Upsert
    suspend fun upsert(entry: JournalEntryEntity)

    @Query("UPDATE journal_entries SET isFavorite = :isFavorite WHERE id = :entryId")
    suspend fun updateFavorite(entryId: String, isFavorite: Boolean)

    @Query("UPDATE journal_entries SET isBookmarked = :isBookmarked WHERE id = :entryId")
    suspend fun updateBookmark(entryId: String, isBookmarked: Boolean)

    @Query("UPDATE journal_entries SET categoryId = :categoryId WHERE id = :entryId")
    suspend fun updateCategory(entryId: String, categoryId: String?)

    @Query("UPDATE journal_entries SET spaceId = :spaceId WHERE id = :entryId")
    suspend fun updateSpace(entryId: String, spaceId: String)

    @Query("UPDATE journal_entries SET categoryId = NULL WHERE categoryId = :categoryId")
    suspend fun clearCategoryFromEntries(categoryId: String)

    @Query("DELETE FROM journal_entries WHERE id = :entryId")
    suspend fun deleteById(entryId: String)

    @Query(
        """
        SELECT journal_entries.* FROM journal_entries
        JOIN journal_entries_fts ON journal_entries.rowid = journal_entries_fts.rowid
        WHERE journal_entries.status = 'PUBLISHED'
          AND journal_entries_fts MATCH :ftsQuery
        ORDER BY journal_entries.occurredDate DESC, journal_entries.createdAtUtc DESC
        LIMIT :limit
        """,
    )
    suspend fun searchPublishedFts(ftsQuery: String, limit: Int = 50): List<JournalEntryEntity>

    @Query("INSERT INTO journal_entries_fts(journal_entries_fts) VALUES('rebuild')")
    suspend fun rebuildFtsIndex()
}

@Dao
interface EntryRevisionDao {
    @Query("SELECT * FROM entry_revisions WHERE entryId = :entryId ORDER BY revisionNumber DESC")
    fun observeForEntry(entryId: String): Flow<List<EntryRevisionEntity>>

    @Query("SELECT * FROM entry_revisions WHERE entryId = :entryId ORDER BY revisionNumber DESC")
    suspend fun getForEntry(entryId: String): List<EntryRevisionEntity>

    @Query("SELECT * FROM entry_revisions")
    suspend fun getAll(): List<EntryRevisionEntity>

    @Query("SELECT * FROM entry_revisions WHERE id = :revisionId LIMIT 1")
    suspend fun getById(revisionId: String): EntryRevisionEntity?

    @Query("SELECT * FROM entry_revisions WHERE entryId = :entryId ORDER BY revisionNumber DESC LIMIT 1")
    suspend fun getLatestForEntry(entryId: String): EntryRevisionEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(revision: EntryRevisionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(revisions: List<EntryRevisionEntity>)

    @Query("UPDATE entry_revisions SET isPinned = :isPinned WHERE id = :revisionId")
    suspend fun updatePinned(revisionId: String, isPinned: Boolean)

    @Query("DELETE FROM entry_revisions WHERE id IN (:revisionIds)")
    suspend fun deleteByIds(revisionIds: List<String>)
}

data class TagWithCountRow(
    val id: String,
    val name: String,
    val normalizedName: String,
    val createdAtUtc: Long,
    val entryCount: Int,
)

@Dao
interface TagDao {
    @Query(
        """
        SELECT t.id, t.name, t.normalizedName, t.createdAtUtc,
               COUNT(CASE WHEN je.status IN ('PUBLISHED', 'ARCHIVED') THEN 1 END) AS entryCount
        FROM tags t
        LEFT JOIN entry_tag_cross_ref ref ON t.id = ref.tagId
        LEFT JOIN journal_entries je ON ref.entryId = je.id
        GROUP BY t.id
        ORDER BY t.name COLLATE NOCASE ASC
        """,
    )
    fun observeAllWithCounts(): Flow<List<TagWithCountRow>>

    @Query(
        """
        SELECT t.* FROM tags t
        INNER JOIN entry_tag_cross_ref ref ON t.id = ref.tagId
        WHERE ref.entryId = :entryId
        ORDER BY t.name COLLATE NOCASE ASC
        """,
    )
    fun observeTagsForEntry(entryId: String): Flow<List<TagEntity>>

    @Query("SELECT * FROM tags")
    suspend fun getAll(): List<TagEntity>

    @Query("SELECT * FROM entry_tag_cross_ref")
    suspend fun getAllCrossRefs(): List<EntryTagCrossRef>

    @Query("SELECT * FROM tags WHERE normalizedName = :normalizedName LIMIT 1")
    suspend fun getByNormalizedName(normalizedName: String): TagEntity?

    @Query("SELECT * FROM tags WHERE id = :tagId LIMIT 1")
    suspend fun getById(tagId: String): TagEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(tag: TagEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(tags: List<TagEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllCrossRefs(refs: List<EntryTagCrossRef>)

    @Query("UPDATE tags SET name = :name, normalizedName = :normalizedName WHERE id = :tagId")
    suspend fun rename(tagId: String, name: String, normalizedName: String)

    @Query("DELETE FROM tags WHERE id = :tagId")
    suspend fun deleteById(tagId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addEntryTagRef(ref: EntryTagCrossRef)

    @Query("DELETE FROM entry_tag_cross_ref WHERE entryId = :entryId AND tagId = :tagId")
    suspend fun removeEntryTagRef(entryId: String, tagId: String)
}

data class CategoryWithCountRow(
    val id: String,
    val name: String,
    val normalizedName: String,
    val createdAtUtc: Long,
    val entryCount: Int,
)

@Dao
interface CategoryDao {
    @Query(
        """
        SELECT c.id, c.name, c.normalizedName, c.createdAtUtc,
               COUNT(CASE WHEN je.status IN ('PUBLISHED', 'ARCHIVED') THEN 1 END) AS entryCount
        FROM categories c
        LEFT JOIN journal_entries je ON je.categoryId = c.id
        GROUP BY c.id
        ORDER BY c.name COLLATE NOCASE ASC
        """,
    )
    fun observeAllWithCounts(): Flow<List<CategoryWithCountRow>>

    @Query("SELECT * FROM categories")
    suspend fun getAll(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :categoryId LIMIT 1")
    suspend fun getById(categoryId: String): CategoryEntity?

    @Query("SELECT * FROM categories WHERE normalizedName = :normalizedName LIMIT 1")
    suspend fun getByNormalizedName(normalizedName: String): CategoryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(category: CategoryEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(categories: List<CategoryEntity>)

    @Query("UPDATE categories SET name = :name, normalizedName = :normalizedName WHERE id = :categoryId")
    suspend fun rename(categoryId: String, name: String, normalizedName: String)

    @Query("DELETE FROM categories WHERE id = :categoryId")
    suspend fun deleteById(categoryId: String)
}

@Dao
interface DeletedEntryMarkerDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(marker: DeletedEntryMarkerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(markers: List<DeletedEntryMarkerEntity>)

    @Query("SELECT * FROM deleted_entry_markers")
    suspend fun getAll(): List<DeletedEntryMarkerEntity>

    @Query("SELECT * FROM deleted_entry_markers WHERE entryId = :entryId LIMIT 1")
    suspend fun getById(entryId: String): DeletedEntryMarkerEntity?
}

@Dao
interface JournalDraftDao {
    @Query("SELECT * FROM journal_drafts ORDER BY updatedAtUtc DESC")
    fun observeAllDrafts(): Flow<List<JournalDraftEntity>>

    @Query("SELECT * FROM journal_drafts")
    suspend fun getAll(): List<JournalDraftEntity>

    @Query("SELECT COUNT(*) FROM journal_drafts")
    suspend fun countAll(): Int

    @Query("SELECT * FROM journal_drafts WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): JournalDraftEntity?

    @Query("SELECT * FROM journal_drafts WHERE entryId = :entryId LIMIT 1")
    suspend fun getByEntryId(entryId: String): JournalDraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(draft: JournalDraftEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(drafts: List<JournalDraftEntity>)

    @Query("DELETE FROM journal_drafts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM journal_drafts WHERE entryId = :entryId")
    suspend fun deleteByEntryId(entryId: String)
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM journal_templates ORDER BY updatedAtUtc DESC, name ASC")
    fun observeTemplates(): Flow<List<JournalTemplateEntity>>

    @Query("SELECT * FROM journal_templates")
    suspend fun getAllTemplates(): List<JournalTemplateEntity>

    @Query("SELECT COUNT(*) FROM journal_templates")
    suspend fun countAllTemplates(): Int

    @Query("SELECT * FROM template_versions")
    suspend fun getAllVersions(): List<TemplateVersionEntity>

    @Query("SELECT * FROM journal_templates WHERE id = :templateId LIMIT 1")
    suspend fun getTemplateById(templateId: String): JournalTemplateEntity?

    @Query("SELECT * FROM journal_templates WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getTemplateByName(name: String): JournalTemplateEntity?

    @Query(
        """
        SELECT * FROM template_versions
        WHERE templateId = :templateId
        ORDER BY versionNumber DESC
        LIMIT 1
        """,
    )
    suspend fun getLatestVersion(templateId: String): TemplateVersionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTemplate(template: JournalTemplateEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllTemplates(templates: List<JournalTemplateEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertVersion(version: TemplateVersionEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllVersions(versions: List<TemplateVersionEntity>)

    @Query("DELETE FROM journal_templates WHERE id = :templateId")
    suspend fun deleteTemplate(templateId: String)

    @Transaction
    suspend fun saveTemplateWithVersion(
        template: JournalTemplateEntity,
        version: TemplateVersionEntity,
    ) {
        upsertTemplate(template)
        insertVersion(version)
    }
}

data class LinkedAttachmentRow(
    val id: String,
    val mediaType: String,
    val sha256Hex: String,
    val mimeType: String,
    val byteSize: Long,
    val encryptedFileName: String,
    val thumbnailFileName: String?,
    val width: Int?,
    val height: Int?,
    val createdAtUtc: Long,
    val originalFileName: String?,
    val durationMs: Long?,
    val sampleRateHz: Int?,
    val codec: String?,
    val transcriptText: String?,
    val transcriptLanguage: String?,
    val transcriptStatus: String?,
    val transcriptUpdatedAtUtc: Long?,
    val sortOrder: Int,
    val caption: String?,
    val displayLabel: String?,
)

@Dao
interface EntryAttachmentDao {
    @Query(
        """
        SELECT a.*, ref.sortOrder, ref.caption, ref.displayLabel
        FROM attachments a
        INNER JOIN entry_attachment_cross_ref ref ON a.id = ref.attachmentId
        WHERE ref.entryId = :entryId
        ORDER BY ref.sortOrder ASC, ref.createdAtUtc ASC
        """,
    )
    fun observeForEntry(entryId: String): Flow<List<LinkedAttachmentRow>>

    @Query(
        """
        SELECT a.*, ref.sortOrder, ref.caption, ref.displayLabel
        FROM attachments a
        INNER JOIN entry_attachment_cross_ref ref ON a.id = ref.attachmentId
        WHERE ref.entryId = :entryId
        ORDER BY ref.sortOrder ASC, ref.createdAtUtc ASC
        """,
    )
    suspend fun getForEntry(entryId: String): List<LinkedAttachmentRow>

    @Query(
        """
        SELECT a.*, ref.sortOrder, ref.caption, ref.displayLabel
        FROM attachments a
        INNER JOIN draft_attachment_cross_ref ref ON a.id = ref.attachmentId
        WHERE ref.draftId = :draftId
        ORDER BY ref.sortOrder ASC, ref.createdAtUtc ASC
        """,
    )
    fun observeForDraft(draftId: String): Flow<List<LinkedAttachmentRow>>

    @Query(
        """
        SELECT a.*, ref.sortOrder, ref.caption, ref.displayLabel
        FROM attachments a
        INNER JOIN draft_attachment_cross_ref ref ON a.id = ref.attachmentId
        WHERE ref.draftId = :draftId
        ORDER BY ref.sortOrder ASC, ref.createdAtUtc ASC
        """,
    )
    suspend fun getForDraft(draftId: String): List<LinkedAttachmentRow>

    @Query("SELECT * FROM entry_attachment_cross_ref")
    suspend fun getAllEntryRefs(): List<EntryAttachmentCrossRef>

    @Query("SELECT * FROM draft_attachment_cross_ref")
    suspend fun getAllDraftRefs(): List<DraftAttachmentCrossRef>

    @Query("SELECT * FROM revision_attachment_refs")
    suspend fun getAllRevisionRefs(): List<RevisionAttachmentRefEntity>

    @Query("SELECT * FROM entry_attachment_cross_ref WHERE entryId = :entryId ORDER BY sortOrder ASC")
    suspend fun getRawEntryRefs(entryId: String): List<EntryAttachmentCrossRef>

    @Query("SELECT * FROM draft_attachment_cross_ref WHERE draftId = :draftId ORDER BY sortOrder ASC")
    suspend fun getRawDraftRefs(draftId: String): List<DraftAttachmentCrossRef>

    @Query("SELECT * FROM revision_attachment_refs WHERE revisionId = :revisionId ORDER BY sortOrder ASC")
    suspend fun getRawRevisionRefs(revisionId: String): List<RevisionAttachmentRefEntity>

    @Upsert
    suspend fun upsertEntryRef(ref: EntryAttachmentCrossRef)

    @Upsert
    suspend fun upsertDraftRef(ref: DraftAttachmentCrossRef)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllEntryRefs(refs: List<EntryAttachmentCrossRef>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllDraftRefs(refs: List<DraftAttachmentCrossRef>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllRevisionRefs(refs: List<RevisionAttachmentRefEntity>)

    @Query("DELETE FROM entry_attachment_cross_ref WHERE entryId = :entryId AND attachmentId = :attachmentId")
    suspend fun deleteEntryRef(entryId: String, attachmentId: String)

    @Query("DELETE FROM draft_attachment_cross_ref WHERE draftId = :draftId AND attachmentId = :attachmentId")
    suspend fun deleteDraftRef(draftId: String, attachmentId: String)

    @Query("DELETE FROM entry_attachment_cross_ref WHERE entryId = :entryId")
    suspend fun deleteAllEntryRefs(entryId: String)

    @Query("DELETE FROM draft_attachment_cross_ref WHERE draftId = :draftId")
    suspend fun deleteAllDraftRefs(draftId: String)

    @Query("UPDATE entry_attachment_cross_ref SET sortOrder = :sortOrder WHERE entryId = :entryId AND attachmentId = :attachmentId")
    suspend fun updateEntrySortOrder(entryId: String, attachmentId: String, sortOrder: Int)

    @Query("UPDATE draft_attachment_cross_ref SET sortOrder = :sortOrder WHERE draftId = :draftId AND attachmentId = :attachmentId")
    suspend fun updateDraftSortOrder(draftId: String, attachmentId: String, sortOrder: Int)

    @Query("UPDATE entry_attachment_cross_ref SET caption = :caption WHERE entryId = :entryId AND attachmentId = :attachmentId")
    suspend fun updateEntryCaption(entryId: String, attachmentId: String, caption: String?)

    @Query("UPDATE draft_attachment_cross_ref SET caption = :caption WHERE draftId = :draftId AND attachmentId = :attachmentId")
    suspend fun updateDraftCaption(draftId: String, attachmentId: String, caption: String?)

    @Query("UPDATE entry_attachment_cross_ref SET displayLabel = :label WHERE entryId = :entryId AND attachmentId = :attachmentId")
    suspend fun updateEntryLabel(entryId: String, attachmentId: String, label: String?)

    @Query("UPDATE draft_attachment_cross_ref SET displayLabel = :label WHERE draftId = :draftId AND attachmentId = :attachmentId")
    suspend fun updateDraftLabel(draftId: String, attachmentId: String, label: String?)
}

@Dao
interface AudioBookmarkDao {
    @Query("SELECT * FROM audio_bookmarks WHERE attachmentId = :attachmentId ORDER BY positionMs ASC, createdAtUtc ASC")
    fun observeForAttachment(attachmentId: String): Flow<List<AudioBookmarkEntity>>

    @Query("SELECT * FROM audio_bookmarks")
    suspend fun getAll(): List<AudioBookmarkEntity>

    @Upsert
    suspend fun upsert(bookmark: AudioBookmarkEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(bookmarks: List<AudioBookmarkEntity>)

    @Query("UPDATE audio_bookmarks SET label = :label WHERE id = :bookmarkId")
    suspend fun updateLabel(bookmarkId: String, label: String?)

    @Query("DELETE FROM audio_bookmarks WHERE id = :bookmarkId")
    suspend fun deleteById(bookmarkId: String)
}

@Dao
interface LocationDao {
    @Query("SELECT * FROM entry_locations WHERE entryId = :entryId LIMIT 1")
    fun observeForEntry(entryId: String): Flow<EntryLocationEntity?>

    @Query("SELECT * FROM entry_locations WHERE entryId = :entryId LIMIT 1")
    suspend fun getForEntry(entryId: String): EntryLocationEntity?

    @Query("SELECT * FROM draft_locations WHERE draftId = :draftId LIMIT 1")
    fun observeForDraft(draftId: String): Flow<DraftLocationEntity?>

    @Query("SELECT * FROM draft_locations WHERE draftId = :draftId LIMIT 1")
    suspend fun getForDraft(draftId: String): DraftLocationEntity?

    @Query("SELECT * FROM entry_locations")
    suspend fun getAllEntryLocations(): List<EntryLocationEntity>

    @Query("SELECT * FROM draft_locations")
    suspend fun getAllDraftLocations(): List<DraftLocationEntity>

    @Upsert
    suspend fun upsertEntryLocation(location: EntryLocationEntity)

    @Upsert
    suspend fun upsertDraftLocation(location: DraftLocationEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllEntryLocations(locations: List<EntryLocationEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllDraftLocations(locations: List<DraftLocationEntity>)

    @Query("DELETE FROM entry_locations WHERE entryId = :entryId")
    suspend fun deleteEntryLocation(entryId: String)

    @Query("DELETE FROM draft_locations WHERE draftId = :draftId")
    suspend fun deleteDraftLocation(draftId: String)
}

data class ReflectionEntryRow(
    val entryId: String,
    val title: String?,
    val entryType: String,
    val spaceId: String,
    val occurredDate: String,
    val status: String,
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

@Dao
interface ReflectionDao {
    @Query(
        """
        SELECT je.id AS entryId, je.title, je.entryType, je.spaceId, je.occurredDate, je.status,
               rm.reflectionKind, rm.periodStartDate, rm.periodEndDate, rm.systemTemplateId,
               rm.templateTitleSnapshot, rm.referencedEntryIdsJson, rm.isCompleted,
               rm.createdAtUtc, rm.updatedAtUtc
        FROM reflection_metadata rm
        INNER JOIN journal_entries je ON rm.entryId = je.id
        WHERE je.status IN ('PUBLISHED', 'ARCHIVED')
          AND (:kind IS NULL OR rm.reflectionKind = :kind)
          AND (:spaceId IS NULL OR je.spaceId = :spaceId)
        ORDER BY rm.periodStartDate DESC, rm.updatedAtUtc DESC
        """,
    )
    fun observeReflections(kind: String? = null, spaceId: String? = null): Flow<List<ReflectionEntryRow>>

    @Query("SELECT * FROM reflection_metadata WHERE entryId = :entryId LIMIT 1")
    fun observeForEntry(entryId: String): Flow<ReflectionMetadataEntity?>

    @Query("SELECT * FROM reflection_metadata WHERE entryId = :entryId LIMIT 1")
    suspend fun getForEntry(entryId: String): ReflectionMetadataEntity?

    @Query("SELECT * FROM reflection_metadata WHERE reflectionKind = :kind AND periodStartDate = :periodStartDate LIMIT 1")
    suspend fun findByKindAndPeriod(kind: String, periodStartDate: String): ReflectionMetadataEntity?

    @Query("SELECT * FROM reflection_metadata")
    suspend fun getAll(): List<ReflectionMetadataEntity>

    @Upsert
    suspend fun upsert(entity: ReflectionMetadataEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<ReflectionMetadataEntity>)
}

@Dao
interface LessonDao {
    @Query(
        """
        SELECT * FROM lessons
        WHERE (:spaceId IS NULL OR spaceId = :spaceId)
          AND (:categoryId IS NULL OR categoryId = :categoryId)
        ORDER BY isFavorite DESC, updatedAtUtc DESC
        """,
    )
    fun observeLessons(spaceId: String? = null, categoryId: String? = null): Flow<List<LessonEntity>>

    @Query("SELECT * FROM lessons WHERE sourceEntryId = :entryId ORDER BY updatedAtUtc DESC")
    fun observeLessonsForEntry(entryId: String): Flow<List<LessonEntity>>

    @Query(
        """
        SELECT l.* FROM lessons l
        INNER JOIN lesson_tag_cross_ref ref ON l.id = ref.lessonId
        WHERE ref.tagId = :tagId
        ORDER BY l.updatedAtUtc DESC
        """,
    )
    fun observeByTag(tagId: String): Flow<List<LessonEntity>>

    @Query("SELECT * FROM lessons WHERE id = :lessonId LIMIT 1")
    fun observeById(lessonId: String): Flow<LessonEntity?>

    @Query("SELECT * FROM lessons WHERE id = :lessonId LIMIT 1")
    suspend fun getById(lessonId: String): LessonEntity?

    @Query(
        """
        SELECT t.* FROM tags t
        INNER JOIN lesson_tag_cross_ref ref ON t.id = ref.tagId
        WHERE ref.lessonId = :lessonId
        ORDER BY t.name COLLATE NOCASE ASC
        """,
    )
    fun observeTagsForLesson(lessonId: String): Flow<List<TagEntity>>

    @Query("SELECT * FROM lessons")
    suspend fun getAll(): List<LessonEntity>

    @Query("SELECT * FROM lesson_tag_cross_ref")
    suspend fun getAllTagCrossRefs(): List<LessonTagCrossRef>

    @Upsert
    suspend fun upsert(lesson: LessonEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(lessons: List<LessonEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTagRef(ref: LessonTagCrossRef)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllTagRefs(refs: List<LessonTagCrossRef>)

    @Query("DELETE FROM lesson_tag_cross_ref WHERE lessonId = :lessonId AND tagId = :tagId")
    suspend fun removeTagRef(lessonId: String, tagId: String)

    @Query("DELETE FROM lessons WHERE id = :lessonId")
    suspend fun deleteById(lessonId: String)
}

@Dao
interface DecisionDao {
    @Query(
        """
        SELECT * FROM decisions
        WHERE (:spaceId IS NULL OR spaceId = :spaceId)
          AND (:status IS NULL OR status = :status)
        ORDER BY decisionDate DESC, updatedAtUtc DESC
        """,
    )
    fun observeDecisions(spaceId: String? = null, status: String? = null): Flow<List<DecisionEntity>>

    @Query("SELECT * FROM decisions WHERE id = :decisionId LIMIT 1")
    fun observeById(decisionId: String): Flow<DecisionEntity?>

    @Query("SELECT * FROM decisions WHERE id = :decisionId LIMIT 1")
    suspend fun getById(decisionId: String): DecisionEntity?

    @Query("SELECT * FROM decisions WHERE entryId = :entryId LIMIT 1")
    suspend fun getByEntryId(entryId: String): DecisionEntity?

    @Query("SELECT * FROM decision_reviews WHERE decisionId = :decisionId ORDER BY scheduledDate ASC, createdAtUtc ASC")
    fun observeReviewsForDecision(decisionId: String): Flow<List<DecisionReviewEntity>>

    @Query("SELECT * FROM decision_reviews WHERE status = 'SCHEDULED' ORDER BY scheduledDate ASC")
    fun observeScheduledReviews(): Flow<List<DecisionReviewEntity>>

    @Query("SELECT * FROM decision_reviews WHERE id = :reviewId LIMIT 1")
    suspend fun getReviewById(reviewId: String): DecisionReviewEntity?

    @Query(
        """
        SELECT t.* FROM tags t
        INNER JOIN decision_tag_cross_ref ref ON t.id = ref.tagId
        WHERE ref.decisionId = :decisionId
        ORDER BY t.name COLLATE NOCASE ASC
        """,
    )
    fun observeTagsForDecision(decisionId: String): Flow<List<TagEntity>>

    @Query("SELECT * FROM decisions")
    suspend fun getAll(): List<DecisionEntity>

    @Query("SELECT * FROM decision_reviews")
    suspend fun getAllReviews(): List<DecisionReviewEntity>

    @Query("SELECT * FROM decision_tag_cross_ref")
    suspend fun getAllTagCrossRefs(): List<DecisionTagCrossRef>

    @Upsert
    suspend fun upsert(decision: DecisionEntity)

    @Upsert
    suspend fun upsertReview(review: DecisionReviewEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(decisions: List<DecisionEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllReviews(reviews: List<DecisionReviewEntity>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTagRef(ref: DecisionTagCrossRef)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllTagRefs(refs: List<DecisionTagCrossRef>)

    @Query("DELETE FROM decision_tag_cross_ref WHERE decisionId = :decisionId AND tagId = :tagId")
    suspend fun removeTagRef(decisionId: String, tagId: String)

    @Query("DELETE FROM decisions WHERE id = :decisionId")
    suspend fun deleteById(decisionId: String)
}

@Dao
interface FutureLetterDao {
    @Query(
        """
        SELECT fl.* FROM future_letters fl
        INNER JOIN journal_entries je ON fl.entryId = je.id
        WHERE je.status IN ('PUBLISHED', 'ARCHIVED')
          AND (:spaceId IS NULL OR fl.spaceId = :spaceId)
        ORDER BY fl.revealDate ASC, fl.createdAtUtc DESC
        """,
    )
    fun observeLetters(spaceId: String? = null): Flow<List<FutureLetterEntity>>

    @Query("SELECT * FROM future_letters WHERE id = :letterId LIMIT 1")
    fun observeById(letterId: String): Flow<FutureLetterEntity?>

    @Query("SELECT * FROM future_letters WHERE id = :letterId LIMIT 1")
    suspend fun getById(letterId: String): FutureLetterEntity?

    @Query("SELECT * FROM future_letters WHERE entryId = :entryId LIMIT 1")
    suspend fun getByEntryId(entryId: String): FutureLetterEntity?

    @Query(
        """
        SELECT fl.* FROM future_letters fl
        INNER JOIN journal_entries je ON fl.entryId = je.id
        WHERE fl.status = 'SEALED' AND fl.revealDate <= :todayDate AND je.status IN ('PUBLISHED', 'ARCHIVED')
        """,
    )
    suspend fun getSealedLettersDueBy(todayDate: String): List<FutureLetterEntity>

    @Query("SELECT * FROM future_letters")
    suspend fun getAll(): List<FutureLetterEntity>

    @Upsert
    suspend fun upsert(letter: FutureLetterEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(letters: List<FutureLetterEntity>)

    @Query("DELETE FROM future_letters WHERE id = :letterId")
    suspend fun deleteById(letterId: String)
}

@Dao
interface LocalReminderDao {
    @Query("SELECT * FROM local_reminders WHERE status = 'PENDING' ORDER BY triggerDate ASC")
    suspend fun getAllPending(): List<LocalReminderEntity>

    @Query("SELECT * FROM local_reminders WHERE targetId = :targetId LIMIT 1")
    suspend fun getByTargetId(targetId: String): LocalReminderEntity?

    @Query("SELECT * FROM local_reminders")
    suspend fun getAll(): List<LocalReminderEntity>

    @Upsert
    suspend fun upsert(reminder: LocalReminderEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(reminders: List<LocalReminderEntity>)

    @Query("UPDATE local_reminders SET status = :status, updatedAtUtc = :updatedAtUtc WHERE targetId = :targetId")
    suspend fun updateStatusByTarget(targetId: String, status: String, updatedAtUtc: Long)

    @Query("DELETE FROM local_reminders WHERE targetId = :targetId")
    suspend fun deleteByTargetId(targetId: String)
}

data class DateCountTuple(
    val date: String,
    val entryCount: Int,
)

data class PublishedTimestampTuple(
    val id: String,
    val publishedAtUtc: Long,
    val occurredZoneId: String,
)

data class EntryTypeCountTuple(
    val entryType: String,
    val count: Int,
)

data class SpaceCountTuple(
    val spaceId: String,
    val count: Int,
)

data class TagStatTuple(
    val tagId: String,
    val tagName: String,
    val entryCount: Int,
    val firstOccurredDate: String?,
    val lastOccurredDate: String?,
)

data class CategoryStatTuple(
    val categoryId: String?,
    val categoryName: String,
    val entryCount: Int,
)

data class EntryBodyTuple(
    val id: String,
    val markdownBody: String,
)

data class MediaStatTuple(
    val mediaType: String,
    val distinctCount: Int,
    val totalBytes: Long,
)

data class IdNameTuple(
    val id: String,
    val name: String,
)

data class SearchFtsHitTuple(
    val recordId: String,
    val recordKind: String,
    val spaceId: String,
    val occurredDate: String,
    val titleText: String,
    val snippetText: String,
)

@Dao
interface SearchAndAnalyticsDao {

    // --- Chronological & Milestone Timeline (F34, F37) ---

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE status = 'PUBLISHED'
          AND (:spaceId IS NULL OR spaceId = :spaceId)
          AND (:entryType IS NULL OR entryType = :entryType)
          AND (:chapterId IS NULL OR id IN (
              SELECT entryId FROM entry_chapter_cross_ref WHERE chapterId = :chapterId
          ))
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        ORDER BY occurredDate DESC, COALESCE(occurredTime, '23:59:59') DESC, publishedAtUtc DESC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getTimelinePageDesc(
        spaceId: String?,
        entryType: String?,
        chapterId: String?,
        limit: Int,
        offset: Int,
    ): List<JournalEntryEntity>

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE status = 'PUBLISHED'
          AND (:spaceId IS NULL OR spaceId = :spaceId)
          AND (:entryType IS NULL OR entryType = :entryType)
          AND (:chapterId IS NULL OR id IN (
              SELECT entryId FROM entry_chapter_cross_ref WHERE chapterId = :chapterId
          ))
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        ORDER BY occurredDate ASC, COALESCE(occurredTime, '00:00:00') ASC, publishedAtUtc ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getTimelinePageAsc(
        spaceId: String?,
        entryType: String?,
        chapterId: String?,
        limit: Int,
        offset: Int,
    ): List<JournalEntryEntity>

    // --- Calendar (F35) ---

    @Query(
        """
        SELECT occurredDate AS date, COUNT(*) AS entryCount
        FROM journal_entries
        WHERE status = 'PUBLISHED'
          AND occurredDate LIKE :yearMonthPrefix || '%'
          AND (:spaceId IS NULL OR spaceId = :spaceId)
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        GROUP BY occurredDate
        ORDER BY occurredDate ASC
        """,
    )
    suspend fun getMonthlyCalendarCounts(yearMonthPrefix: String, spaceId: String?): List<DateCountTuple>

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE status = 'PUBLISHED'
          AND occurredDate = :date
          AND (:spaceId IS NULL OR spaceId = :spaceId)
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        ORDER BY COALESCE(occurredTime, '23:59:59') DESC, publishedAtUtc DESC
        """,
    )
    suspend fun getEntriesForDate(date: String, spaceId: String?): List<JournalEntryEntity>

    // --- Memories (F36, F38, F39) ---

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE status = 'PUBLISHED'
          AND excludeFromMemories = 0
          AND occurredDate LIKE '%-' || :monthDaySuffix
          AND occurredDate < :currentYearPrefix || '-01-01'
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        ORDER BY occurredDate DESC
        """,
    )
    suspend fun getOnThisDayCandidates(monthDaySuffix: String, currentYearPrefix: String): List<JournalEntryEntity>

    @Query(
        """
        SELECT COUNT(*) FROM journal_entries
        WHERE status = 'PUBLISHED'
          AND excludeFromMemories = 0
          AND occurredDate <= :todayDate
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        """,
    )
    suspend fun countRandomMemoryCandidates(todayDate: String): Int

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE status = 'PUBLISHED'
          AND excludeFromMemories = 0
          AND occurredDate <= :todayDate
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        ORDER BY id ASC
        LIMIT 1 OFFSET :offset
        """,
    )
    suspend fun getRandomMemoryCandidateAt(todayDate: String, offset: Int): JournalEntryEntity?

    @Query("UPDATE journal_entries SET excludeFromMemories = :excluded, updatedAtUtc = :updatedAtUtc WHERE id = :entryId")
    suspend fun setExcludeFromMemories(entryId: String, excluded: Boolean, updatedAtUtc: Long)

    // --- Full-Text Search (F41-F44) ---

    @RawQuery
    suspend fun rawSearchFts(query: SupportSQLiteQuery): List<SearchFtsHitTuple>

    @RawQuery
    suspend fun rawSearchEntriesNoText(query: SupportSQLiteQuery): List<JournalEntryEntity>

    @Query("DELETE FROM chronicle_search_fts")
    suspend fun clearSearchFts()

    @Query("DELETE FROM chronicle_search_fts WHERE recordKind = :recordKind AND recordId = :recordId")
    suspend fun deleteSearchFtsDoc(recordKind: String, recordId: String)

    @Insert
    suspend fun insertSearchFtsBatch(items: List<ChronicleSearchFtsEntity>)

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE status IN ('PUBLISHED', 'ARCHIVED')
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        """,
    )
    suspend fun getSearchableEntries(): List<JournalEntryEntity>

    @Query("SELECT etc.entryId AS id, t.name AS name FROM entry_tag_cross_ref etc INNER JOIN tags t ON etc.tagId = t.id")
    suspend fun getEntryTagsJoined(): List<IdNameTuple>

    @Query("SELECT ecc.entryId AS id, c.title AS name FROM entry_chapter_cross_ref ecc INNER JOIN chapters c ON ecc.chapterId = c.id")
    suspend fun getEntryChaptersJoined(): List<IdNameTuple>

    @Query("SELECT ecc.entryId AS id, c.title AS name FROM entry_collection_cross_ref ecc INNER JOIN collections c ON ecc.collectionId = c.id")
    suspend fun getEntryCollectionsJoined(): List<IdNameTuple>

    @Query(
        """
        SELECT eac.entryId AS id,
               TRIM(COALESCE(eac.caption, '') || ' ' || COALESCE(eac.displayLabel, '') || ' ' || COALESCE(a.originalFileName, '') || ' ' || COALESCE(a.transcriptText, '')) AS name
        FROM entry_attachment_cross_ref eac
        INNER JOIN attachments a ON eac.attachmentId = a.id
        """,
    )
    suspend fun getEntryMediaTextJoined(): List<IdNameTuple>

    @Query("SELECT entryId AS id, COALESCE(placeName, '') AS name FROM entry_locations WHERE placeName IS NOT NULL")
    suspend fun getEntryLocationsJoined(): List<IdNameTuple>

    @Query("SELECT entryId AS id, TRIM(COALESCE(templateTitleSnapshot, '') || ' ' || reflectionKind) AS name FROM reflection_metadata")
    suspend fun getReflectionMetadataJoined(): List<IdNameTuple>

    @Query("SELECT ltc.lessonId AS id, t.name AS name FROM lesson_tag_cross_ref ltc INNER JOIN tags t ON ltc.tagId = t.id")
    suspend fun getLessonTagsJoined(): List<IdNameTuple>

    @Query("SELECT dtc.decisionId AS id, t.name AS name FROM decision_tag_cross_ref dtc INNER JOIN tags t ON dtc.tagId = t.id")
    suspend fun getDecisionTagsJoined(): List<IdNameTuple>

    @Query("SELECT decisionId AS id, TRIM(COALESCE(observedOutcome, '') || ' ' || COALESCE(lessonsLearned, '') || ' ' || COALESCE(followUpAction, '')) AS name FROM decision_reviews WHERE status = 'COMPLETED'")
    suspend fun getCompletedDecisionReviewsJoined(): List<IdNameTuple>

    // --- Analytics & Statistics (F45-F49) ---

    @Query(
        """
        SELECT id, publishedAtUtc, occurredZoneId
        FROM journal_entries
        WHERE status IN ('PUBLISHED', 'ARCHIVED')
          AND publishedAtUtc IS NOT NULL
          AND (:spaceId IS NULL OR spaceId = :spaceId)
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        """,
    )
    suspend fun getPublishedTimestamps(spaceId: String?): List<PublishedTimestampTuple>

    @Query(
        """
        SELECT COUNT(*) FROM journal_entries
        WHERE status = :status
          AND (:spaceId IS NULL OR spaceId = :spaceId)
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        """,
    )
    suspend fun countEntriesByStatus(status: String, spaceId: String?): Int

    @Query(
        """
        SELECT entryType, COUNT(*) AS count
        FROM journal_entries
        WHERE status IN ('PUBLISHED', 'ARCHIVED')
          AND (:spaceId IS NULL OR spaceId = :spaceId)
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        GROUP BY entryType
        """,
    )
    suspend fun getEntryTypeCounts(spaceId: String?): List<EntryTypeCountTuple>

    @Query(
        """
        SELECT spaceId, COUNT(*) AS count
        FROM journal_entries
        WHERE status IN ('PUBLISHED', 'ARCHIVED')
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        GROUP BY spaceId
        """,
    )
    suspend fun getSpaceCounts(): List<SpaceCountTuple>

    @Query(
        """
        SELECT id, markdownBody
        FROM journal_entries
        WHERE status IN ('PUBLISHED', 'ARCHIVED')
          AND (:spaceId IS NULL OR spaceId = :spaceId)
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        ORDER BY id ASC
        LIMIT :limit OFFSET :offset
        """,
    )
    suspend fun getEntryBodiesPage(spaceId: String?, limit: Int, offset: Int): List<EntryBodyTuple>

    @Query(
        """
        SELECT a.mediaType AS mediaType,
               COUNT(DISTINCT a.id) AS distinctCount,
               COALESCE(SUM(a.byteSize), 0) AS totalBytes
        FROM attachments a
        WHERE a.id IN (
            SELECT DISTINCT eac.attachmentId
            FROM entry_attachment_cross_ref eac
            INNER JOIN journal_entries je ON eac.entryId = je.id
            WHERE je.status IN ('PUBLISHED', 'ARCHIVED')
              AND (:spaceId IS NULL OR je.spaceId = :spaceId)
              AND je.id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        )
        GROUP BY a.mediaType
        """,
    )
    suspend fun getUniqueMediaStats(spaceId: String?): List<MediaStatTuple>

    @Query(
        """
        SELECT COUNT(*) FROM reflection_metadata rm
        INNER JOIN journal_entries je ON rm.entryId = je.id
        WHERE je.status IN ('PUBLISHED', 'ARCHIVED')
          AND (:spaceId IS NULL OR je.spaceId = :spaceId)
          AND je.id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        """,
    )
    suspend fun countReflections(spaceId: String?): Int

    @Query("SELECT COUNT(*) FROM lessons WHERE (:spaceId IS NULL OR spaceId = :spaceId)")
    suspend fun countLessons(spaceId: String?): Int

    @Query("SELECT COUNT(*) FROM decisions WHERE (:spaceId IS NULL OR spaceId = :spaceId)")
    suspend fun countDecisions(spaceId: String?): Int

    @Query(
        """
        SELECT COUNT(*) FROM decision_reviews dr
        INNER JOIN decisions d ON dr.decisionId = d.id
        WHERE dr.status = 'COMPLETED'
          AND (:spaceId IS NULL OR d.spaceId = :spaceId)
        """,
    )
    suspend fun countCompletedDecisionReviews(spaceId: String?): Int

    @Query("SELECT DISTINCT entryId FROM entry_chapter_cross_ref WHERE chapterId IN (:chapterIds)")
    suspend fun getChapterEntryIds(chapterIds: List<String>): List<String>

    @Query(
        """
        SELECT * FROM journal_entries
        WHERE id IN (:entryIds)
          AND status IN ('PUBLISHED', 'ARCHIVED')
          AND id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        ORDER BY occurredDate ASC
        """,
    )
    suspend fun getEligibleEntriesByIds(entryIds: List<String>): List<JournalEntryEntity>

    @Query(
        """
        SELECT a.mediaType AS mediaType,
               COUNT(DISTINCT a.id) AS distinctCount,
               COALESCE(SUM(a.byteSize), 0) AS totalBytes
        FROM attachments a
        WHERE a.id IN (
            SELECT DISTINCT eac.attachmentId
            FROM entry_attachment_cross_ref eac
            WHERE eac.entryId IN (:entryIds)
        )
        GROUP BY a.mediaType
        """,
    )
    suspend fun getUniqueMediaStatsForEntries(entryIds: List<String>): List<MediaStatTuple>

    @Query("SELECT COUNT(*) FROM lessons WHERE sourceEntryId IN (:entryIds)")
    suspend fun countLessonsForEntries(entryIds: List<String>): Int

    @Query(
        """
        SELECT t.id AS tagId,
               t.name AS tagName,
               COUNT(DISTINCT je.id) AS entryCount,
               MIN(je.occurredDate) AS firstOccurredDate,
               MAX(je.occurredDate) AS lastOccurredDate
        FROM tags t
        INNER JOIN entry_tag_cross_ref etc ON t.id = etc.tagId
        INNER JOIN journal_entries je ON etc.entryId = je.id
        WHERE je.status IN ('PUBLISHED', 'ARCHIVED')
          AND (:spaceId IS NULL OR je.spaceId = :spaceId)
          AND je.id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        GROUP BY t.id, t.name
        ORDER BY entryCount DESC, t.name ASC
        """,
    )
    suspend fun getTagAnalytics(spaceId: String?): List<TagStatTuple>

    @Query(
        """
        SELECT je.categoryId AS categoryId,
               COALESCE(c.name, 'Uncategorized') AS categoryName,
               COUNT(*) AS entryCount
        FROM journal_entries je
        LEFT JOIN categories c ON je.categoryId = c.id
        WHERE je.status IN ('PUBLISHED', 'ARCHIVED')
          AND (:spaceId IS NULL OR je.spaceId = :spaceId)
          AND je.id NOT IN (SELECT entryId FROM future_letters WHERE status = 'SEALED')
        GROUP BY je.categoryId, c.name
        ORDER BY entryCount DESC, categoryName ASC
        """,
    )
    suspend fun getCategoryAnalytics(spaceId: String?): List<CategoryStatTuple>
}
