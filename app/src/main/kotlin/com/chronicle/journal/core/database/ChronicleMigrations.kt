package com.chronicle.journal.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Explicit Room migrations. fallbackToDestructiveMigration() is strictly prohibited.
 */
object ChronicleMigrations {
    val MIGRATION_1_2: Migration = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `journal_entries` ADD COLUMN `currentRevisionId` TEXT")
            db.execSQL("ALTER TABLE `journal_entries` ADD COLUMN `isFavorite` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `journal_entries` ADD COLUMN `isBookmarked` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `journal_entries` ADD COLUMN `categoryId` TEXT")
            db.execSQL("ALTER TABLE `journal_entries` ADD COLUMN `archivedAtUtc` INTEGER")
            db.execSQL("ALTER TABLE `journal_entries` ADD COLUMN `deletedAtUtc` INTEGER")
            db.execSQL("ALTER TABLE `journal_entries` ADD COLUMN `preTrashStatus` TEXT")
            db.execSQL("ALTER TABLE `journal_entries` ADD COLUMN `isLocked` INTEGER NOT NULL DEFAULT 0")

            db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_isFavorite_status` ON `journal_entries` (`isFavorite`, `status`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_isBookmarked_status` ON `journal_entries` (`isBookmarked`, `status`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_categoryId` ON `journal_entries` (`categoryId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_deletedAtUtc` ON `journal_entries` (`deletedAtUtc`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `entry_revisions` (
                    `id` TEXT NOT NULL,
                    `entryId` TEXT NOT NULL,
                    `parentRevisionId` TEXT,
                    `revisionNumber` INTEGER NOT NULL,
                    `titleSnapshot` TEXT,
                    `markdownSnapshot` TEXT NOT NULL,
                    `entryTypeSnapshot` TEXT NOT NULL,
                    `occurredDateSnapshot` TEXT NOT NULL,
                    `occurredTimeSnapshot` TEXT,
                    `occurredZoneIdSnapshot` TEXT NOT NULL,
                    `isOriginalPublished` INTEGER NOT NULL,
                    `isMigratedBaseline` INTEGER NOT NULL,
                    `isPinned` INTEGER NOT NULL,
                    `hasExternalReference` INTEGER NOT NULL DEFAULT 0,
                    `createdAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`entryId`) REFERENCES `journal_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_entry_revisions_entryId_revisionNumber` ON `entry_revisions` (`entryId`, `revisionNumber`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_revisions_entryId_createdAtUtc` ON `entry_revisions` (`entryId`, `createdAtUtc`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `tags` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `normalizedName` TEXT NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_tags_normalizedName` ON `tags` (`normalizedName`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `entry_tag_cross_ref` (
                    `entryId` TEXT NOT NULL,
                    `tagId` TEXT NOT NULL,
                    PRIMARY KEY(`entryId`, `tagId`),
                    FOREIGN KEY(`entryId`) REFERENCES `journal_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_tag_cross_ref_tagId` ON `entry_tag_cross_ref` (`tagId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `categories` (
                    `id` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `normalizedName` TEXT NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_normalizedName` ON `categories` (`normalizedName`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `deleted_entry_markers` (
                    `entryId` TEXT NOT NULL,
                    `deletedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`entryId`)
                )
                """.trimIndent(),
            )

            // Initialise a migrated baseline revision for existing Phase 1A published entries
            db.execSQL(
                """
                INSERT INTO `entry_revisions` (
                    `id`, `entryId`, `parentRevisionId`, `revisionNumber`,
                    `titleSnapshot`, `markdownSnapshot`, `entryTypeSnapshot`,
                    `occurredDateSnapshot`, `occurredTimeSnapshot`, `occurredZoneIdSnapshot`,
                    `isOriginalPublished`, `isMigratedBaseline`, `isPinned`, `hasExternalReference`, `createdAtUtc`
                )
                SELECT
                    lower(
                        hex(randomblob(4)) || '-' ||
                        hex(randomblob(2)) || '-4' ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        substr('89ab', (abs(random()) % 4) + 1, 1) ||
                        substr(hex(randomblob(2)), 2) || '-' ||
                        hex(randomblob(6))
                    ),
                    `id`,
                    NULL,
                    1,
                    `title`,
                    `markdownBody`,
                    `entryType`,
                    `occurredDate`,
                    `occurredTime`,
                    `occurredZoneId`,
                    0,
                    1,
                    0,
                    0,
                    `updatedAtUtc`
                FROM `journal_entries`
                WHERE `status` = 'PUBLISHED'
                """.trimIndent(),
            )

            db.execSQL(
                """
                UPDATE `journal_entries`
                SET `currentRevisionId` = (
                    SELECT `id` FROM `entry_revisions`
                    WHERE `entry_revisions`.`entryId` = `journal_entries`.`id`
                    ORDER BY `revisionNumber` DESC
                    LIMIT 1
                )
                WHERE `status` = 'PUBLISHED' AND `currentRevisionId` IS NULL
                """.trimIndent(),
            )
        }
    }

    val MIGRATION_2_3: Migration = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `journal_spaces` (
                    `id` TEXT NOT NULL,
                    `kind` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            seedDefaultSpaces(db)

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `attachments` (
                    `id` TEXT NOT NULL,
                    `mediaType` TEXT NOT NULL,
                    `sha256Hex` TEXT NOT NULL,
                    `mimeType` TEXT NOT NULL,
                    `byteSize` INTEGER NOT NULL,
                    `encryptedFileName` TEXT NOT NULL,
                    `thumbnailFileName` TEXT,
                    `width` INTEGER,
                    `height` INTEGER,
                    `createdAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_attachments_sha256Hex` ON `attachments` (`sha256Hex`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `chapters` (
                    `id` TEXT NOT NULL,
                    `parentChapterId` TEXT,
                    `title` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `coverAttachmentId` TEXT,
                    `startDate` TEXT NOT NULL,
                    `endDate` TEXT,
                    `createdAtUtc` INTEGER NOT NULL,
                    `updatedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`parentChapterId`) REFERENCES `chapters`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`coverAttachmentId`) REFERENCES `attachments`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_parentChapterId` ON `chapters` (`parentChapterId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_coverAttachmentId` ON `chapters` (`coverAttachmentId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapters_startDate_endDate` ON `chapters` (`startDate`, `endDate`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `collections` (
                    `id` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    `updatedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_collections_updatedAtUtc` ON `collections` (`updatedAtUtc`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `entry_chapter_cross_ref` (
                    `entryId` TEXT NOT NULL,
                    `chapterId` TEXT NOT NULL,
                    PRIMARY KEY(`entryId`, `chapterId`),
                    FOREIGN KEY(`entryId`) REFERENCES `journal_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`chapterId`) REFERENCES `chapters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_chapter_cross_ref_chapterId` ON `entry_chapter_cross_ref` (`chapterId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `entry_collection_cross_ref` (
                    `entryId` TEXT NOT NULL,
                    `collectionId` TEXT NOT NULL,
                    PRIMARY KEY(`entryId`, `collectionId`),
                    FOREIGN KEY(`entryId`) REFERENCES `journal_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`collectionId`) REFERENCES `collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_collection_cross_ref_collectionId` ON `entry_collection_cross_ref` (`collectionId`)")

            db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_spaceId_status` ON `journal_entries` (`spaceId`, `status`)")
            db.execSQL("UPDATE `journal_entries` SET `spaceId` = 'personal' WHERE `spaceId` IS NULL OR TRIM(`spaceId`) = ''")
            db.execSQL("ALTER TABLE `journal_drafts` ADD COLUMN `spaceId` TEXT NOT NULL DEFAULT 'personal'")
        }
    }

    val MIGRATION_3_4: Migration = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `attachments` ADD COLUMN `originalFileName` TEXT")
            db.execSQL("ALTER TABLE `attachments` ADD COLUMN `durationMs` INTEGER")
            db.execSQL("ALTER TABLE `attachments` ADD COLUMN `sampleRateHz` INTEGER")
            db.execSQL("ALTER TABLE `attachments` ADD COLUMN `codec` TEXT")
            db.execSQL("ALTER TABLE `attachments` ADD COLUMN `transcriptText` TEXT")
            db.execSQL("ALTER TABLE `attachments` ADD COLUMN `transcriptLanguage` TEXT")
            db.execSQL("ALTER TABLE `attachments` ADD COLUMN `transcriptStatus` TEXT")
            db.execSQL("ALTER TABLE `attachments` ADD COLUMN `transcriptUpdatedAtUtc` INTEGER")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `entry_attachment_cross_ref` (
                    `entryId` TEXT NOT NULL,
                    `attachmentId` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `caption` TEXT,
                    `displayLabel` TEXT,
                    `createdAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`entryId`, `attachmentId`),
                    FOREIGN KEY(`entryId`) REFERENCES `journal_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`attachmentId`) REFERENCES `attachments`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_attachment_cross_ref_attachmentId` ON `entry_attachment_cross_ref` (`attachmentId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_entry_attachment_cross_ref_entryId_sortOrder` ON `entry_attachment_cross_ref` (`entryId`, `sortOrder`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `draft_attachment_cross_ref` (
                    `draftId` TEXT NOT NULL,
                    `attachmentId` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `caption` TEXT,
                    `displayLabel` TEXT,
                    `createdAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`draftId`, `attachmentId`),
                    FOREIGN KEY(`draftId`) REFERENCES `journal_drafts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`attachmentId`) REFERENCES `attachments`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_draft_attachment_cross_ref_attachmentId` ON `draft_attachment_cross_ref` (`attachmentId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_draft_attachment_cross_ref_draftId_sortOrder` ON `draft_attachment_cross_ref` (`draftId`, `sortOrder`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `revision_attachment_refs` (
                    `revisionId` TEXT NOT NULL,
                    `attachmentId` TEXT NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `caption` TEXT,
                    `displayLabel` TEXT,
                    PRIMARY KEY(`revisionId`, `attachmentId`),
                    FOREIGN KEY(`revisionId`) REFERENCES `entry_revisions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`attachmentId`) REFERENCES `attachments`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_revision_attachment_refs_attachmentId` ON `revision_attachment_refs` (`attachmentId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_revision_attachment_refs_revisionId_sortOrder` ON `revision_attachment_refs` (`revisionId`, `sortOrder`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `audio_bookmarks` (
                    `id` TEXT NOT NULL,
                    `attachmentId` TEXT NOT NULL,
                    `positionMs` INTEGER NOT NULL,
                    `label` TEXT,
                    `createdAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`attachmentId`) REFERENCES `attachments`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_audio_bookmarks_attachmentId_positionMs` ON `audio_bookmarks` (`attachmentId`, `positionMs`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `entry_locations` (
                    `entryId` TEXT NOT NULL,
                    `latitude` REAL NOT NULL,
                    `longitude` REAL NOT NULL,
                    `accuracyMeters` REAL,
                    `placeName` TEXT,
                    `source` TEXT NOT NULL,
                    `capturedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`entryId`),
                    FOREIGN KEY(`entryId`) REFERENCES `journal_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `draft_locations` (
                    `draftId` TEXT NOT NULL,
                    `latitude` REAL NOT NULL,
                    `longitude` REAL NOT NULL,
                    `accuracyMeters` REAL,
                    `placeName` TEXT,
                    `source` TEXT NOT NULL,
                    `capturedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`draftId`),
                    FOREIGN KEY(`draftId`) REFERENCES `journal_drafts`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
        }
    }

    val MIGRATION_4_5: Migration = object : Migration(4, 5) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `reflection_metadata` (
                    `entryId` TEXT NOT NULL,
                    `reflectionKind` TEXT NOT NULL,
                    `periodStartDate` TEXT NOT NULL,
                    `periodEndDate` TEXT NOT NULL,
                    `systemTemplateId` TEXT,
                    `templateTitleSnapshot` TEXT,
                    `referencedEntryIdsJson` TEXT NOT NULL,
                    `isCompleted` INTEGER NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    `updatedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`entryId`),
                    FOREIGN KEY(`entryId`) REFERENCES `journal_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reflection_metadata_reflectionKind_periodStartDate` ON `reflection_metadata` (`reflectionKind`, `periodStartDate`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_reflection_metadata_isCompleted` ON `reflection_metadata` (`isCompleted`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `lessons` (
                    `id` TEXT NOT NULL,
                    `title` TEXT NOT NULL,
                    `description` TEXT NOT NULL,
                    `contextText` TEXT,
                    `practicalTakeaway` TEXT,
                    `sourceEntryId` TEXT,
                    `sourceRevisionId` TEXT,
                    `sourceExcerpt` TEXT,
                    `categoryId` TEXT,
                    `spaceId` TEXT NOT NULL,
                    `isFavorite` INTEGER NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    `updatedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`sourceEntryId`) REFERENCES `journal_entries`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_lessons_sourceEntryId` ON `lessons` (`sourceEntryId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_lessons_categoryId` ON `lessons` (`categoryId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_lessons_spaceId_updatedAtUtc` ON `lessons` (`spaceId`, `updatedAtUtc`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `lesson_tag_cross_ref` (
                    `lessonId` TEXT NOT NULL,
                    `tagId` TEXT NOT NULL,
                    PRIMARY KEY(`lessonId`, `tagId`),
                    FOREIGN KEY(`lessonId`) REFERENCES `lessons`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_lesson_tag_cross_ref_tagId` ON `lesson_tag_cross_ref` (`tagId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `decisions` (
                    `id` TEXT NOT NULL,
                    `entryId` TEXT,
                    `title` TEXT NOT NULL,
                    `decisionDate` TEXT NOT NULL,
                    `contextStatement` TEXT NOT NULL,
                    `alternativesJson` TEXT NOT NULL,
                    `chosenOption` TEXT NOT NULL,
                    `rationale` TEXT NOT NULL,
                    `assumptions` TEXT,
                    `expectedOutcome` TEXT,
                    `risks` TEXT,
                    `confidenceLevel` INTEGER,
                    `status` TEXT NOT NULL,
                    `categoryId` TEXT,
                    `spaceId` TEXT NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    `updatedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`entryId`) REFERENCES `journal_entries`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                    FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_decisions_entryId` ON `decisions` (`entryId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_decisions_status_decisionDate` ON `decisions` (`status`, `decisionDate`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_decisions_categoryId` ON `decisions` (`categoryId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `decision_reviews` (
                    `id` TEXT NOT NULL,
                    `decisionId` TEXT NOT NULL,
                    `scheduledDate` TEXT NOT NULL,
                    `completedDate` TEXT,
                    `status` TEXT NOT NULL,
                    `observedOutcome` TEXT,
                    `outcomeComparison` TEXT,
                    `assumptionsOutcome` TEXT,
                    `lessonsLearned` TEXT,
                    `decisionRemainsAppropriate` INTEGER,
                    `followUpAction` TEXT,
                    `sourceEntryIdsJson` TEXT NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    `updatedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`decisionId`) REFERENCES `decisions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_decision_reviews_decisionId_scheduledDate` ON `decision_reviews` (`decisionId`, `scheduledDate`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_decision_reviews_status_scheduledDate` ON `decision_reviews` (`status`, `scheduledDate`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `decision_tag_cross_ref` (
                    `decisionId` TEXT NOT NULL,
                    `tagId` TEXT NOT NULL,
                    PRIMARY KEY(`decisionId`, `tagId`),
                    FOREIGN KEY(`decisionId`) REFERENCES `decisions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                    FOREIGN KEY(`tagId`) REFERENCES `tags`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_decision_tag_cross_ref_tagId` ON `decision_tag_cross_ref` (`tagId`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `future_letters` (
                    `id` TEXT NOT NULL,
                    `entryId` TEXT NOT NULL,
                    `titleSnapshot` TEXT,
                    `writtenDate` TEXT NOT NULL,
                    `revealDate` TEXT NOT NULL,
                    `spaceId` TEXT NOT NULL,
                    `status` TEXT NOT NULL,
                    `openedAtUtc` INTEGER,
                    `openedEarly` INTEGER NOT NULL,
                    `followUpNote` TEXT,
                    `createdAtUtc` INTEGER NOT NULL,
                    `updatedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`),
                    FOREIGN KEY(`entryId`) REFERENCES `journal_entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_future_letters_entryId` ON `future_letters` (`entryId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_future_letters_status_revealDate` ON `future_letters` (`status`, `revealDate`)")

            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `local_reminders` (
                    `id` TEXT NOT NULL,
                    `kind` TEXT NOT NULL,
                    `targetId` TEXT NOT NULL,
                    `triggerDate` TEXT NOT NULL,
                    `status` TEXT NOT NULL,
                    `workName` TEXT NOT NULL,
                    `createdAtUtc` INTEGER NOT NULL,
                    `updatedAtUtc` INTEGER NOT NULL,
                    PRIMARY KEY(`id`)
                )
                """.trimIndent(),
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_local_reminders_targetId` ON `local_reminders` (`targetId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_local_reminders_status_triggerDate` ON `local_reminders` (`status`, `triggerDate`)")
        }
    }

    val MIGRATION_5_6: Migration = object : Migration(5, 6) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `journal_entries` ADD COLUMN `excludeFromMemories` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_entryType_status_occurredDate` ON `journal_entries` (`entryType`, `status`, `occurredDate`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_publishedAtUtc` ON `journal_entries` (`publishedAtUtc`)")
            db.execSQL(
                "CREATE VIRTUAL TABLE IF NOT EXISTS `chronicle_search_fts` USING FTS4(" +
                    "`recordId` TEXT NOT NULL, `recordKind` TEXT NOT NULL, `spaceId` TEXT NOT NULL, " +
                    "`occurredDate` TEXT NOT NULL, `titleText` TEXT NOT NULL, `bodyText` TEXT NOT NULL, " +
                    "`metadataText` TEXT NOT NULL, tokenize=unicode61)",
            )
        }
    }

    fun seedDefaultSpaces(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            INSERT OR IGNORE INTO `journal_spaces` (`id`, `kind`, `name`, `description`)
            VALUES
                ('personal', 'PERSONAL', 'Personal', 'Private personal experiences, family memories, and reflections.'),
                ('professional', 'PROFESSIONAL', 'Professional', 'Personal career and learning reflections. Never store confidential government records.')
            """.trimIndent(),
        )
    }
}
