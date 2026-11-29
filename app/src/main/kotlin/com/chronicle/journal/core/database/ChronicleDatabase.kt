package com.chronicle.journal.core.database

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        JournalSpaceEntity::class,
        AttachmentEntity::class,
        ChapterEntity::class,
        CollectionEntity::class,
        JournalEntryEntity::class,
        JournalDraftEntity::class,
        JournalTemplateEntity::class,
        TemplateVersionEntity::class,
        JournalEntryFtsEntity::class,
        ChronicleSearchFtsEntity::class,
        EntryChapterCrossRef::class,
        EntryCollectionCrossRef::class,
        EntryRevisionEntity::class,
        TagEntity::class,
        EntryTagCrossRef::class,
        CategoryEntity::class,
        DeletedEntryMarkerEntity::class,
        EntryAttachmentCrossRef::class,
        DraftAttachmentCrossRef::class,
        RevisionAttachmentRefEntity::class,
        AudioBookmarkEntity::class,
        EntryLocationEntity::class,
        DraftLocationEntity::class,
        ReflectionMetadataEntity::class,
        LessonEntity::class,
        LessonTagCrossRef::class,
        DecisionEntity::class,
        DecisionReviewEntity::class,
        DecisionTagCrossRef::class,
        FutureLetterEntity::class,
        LocalReminderEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class ChronicleDatabase : RoomDatabase() {
    abstract fun spaceDao(): SpaceDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun entryAttachmentDao(): EntryAttachmentDao
    abstract fun audioBookmarkDao(): AudioBookmarkDao
    abstract fun locationDao(): LocationDao
    abstract fun reflectionDao(): ReflectionDao
    abstract fun lessonDao(): LessonDao
    abstract fun decisionDao(): DecisionDao
    abstract fun futureLetterDao(): FutureLetterDao
    abstract fun reminderDao(): LocalReminderDao
    abstract fun searchAndAnalyticsDao(): SearchAndAnalyticsDao
    abstract fun chapterDao(): ChapterDao
    abstract fun collectionDao(): CollectionDao
    abstract fun journalEntryDao(): JournalEntryDao
    abstract fun journalDraftDao(): JournalDraftDao
    abstract fun templateDao(): TemplateDao
    abstract fun revisionDao(): EntryRevisionDao
    abstract fun tagDao(): TagDao
    abstract fun categoryDao(): CategoryDao
    abstract fun deletedEntryMarkerDao(): DeletedEntryMarkerDao
}
