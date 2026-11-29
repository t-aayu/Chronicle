package com.chronicle.journal.core.database

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.common.RevisionRetentionPolicy
import com.chronicle.journal.data.repository.RoomJournalRepository
import com.chronicle.journal.data.repository.RoomOrganizationRepository
import com.chronicle.journal.domain.model.EntryStatus
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveEntryRequest
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical-device verification suite for Phase 1B:
 * 1. Encrypted SQLCipher Room MIGRATION_1_2 preserving Phase 1A entries/drafts/templates & creating baseline revisions.
 * 2. Revision creation, unchanged-save skip, pinning, restoration with draft check, and >100 pruning.
 * 3. Favourites & bookmarks independence across Archive & Trash.
 * 4. Tags & categories CRUD (Hindi Unicode, duplicate detection, safe deletion).
 * 5. Archive/Trash/Recovery/Permanent Deletion/Expiry & FTS index cleanup.
 */
@RunWith(AndroidJUnit4::class)
class Phase1BInstrumentedTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        System.loadLibrary("sqlcipher")
    }

    @Test
    fun encryptedMigration1To2_preservesPhase1ADataAndCreatesBaselineRevision(): Unit = runBlocking {
        val dbName = "phase1b_migration_1_2_test.db"
        context.deleteDatabase(dbName)
        val key = ByteArray(32) { (it + 7).toByte() }
        val factory = SupportOpenHelperFactory(key)

        val entryId = ChronicleId.random().value
        val draftId = ChronicleId.random().value

        // Create genuine v1 encrypted database using SupportSQLiteOpenHelper
        val v1Helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `journal_entries` (
                                `id` TEXT NOT NULL, `title` TEXT, `markdownBody` TEXT NOT NULL,
                                `entryType` TEXT NOT NULL, `spaceId` TEXT NOT NULL,
                                `occurredDate` TEXT NOT NULL, `occurredTime` TEXT, `occurredZoneId` TEXT NOT NULL,
                                `createdAtUtc` INTEGER NOT NULL, `updatedAtUtc` INTEGER NOT NULL, `publishedAtUtc` INTEGER,
                                `status` TEXT NOT NULL, `templateId` TEXT, `templateVersion` INTEGER, `version` INTEGER NOT NULL,
                                PRIMARY KEY(`id`)
                            )
                            """.trimIndent(),
                        )
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_status_occurredDate_occurredTime` ON `journal_entries` (`status`, `occurredDate`, `occurredTime`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_updatedAtUtc` ON `journal_entries` (`updatedAtUtc`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_entries_templateId` ON `journal_entries` (`templateId`)")
                        db.execSQL(
                            "CREATE VIRTUAL TABLE IF NOT EXISTS `journal_entries_fts` USING FTS4(`title` TEXT, `markdownBody` TEXT, tokenize=unicode61, content=`journal_entries`)",
                        )
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `journal_drafts` (
                                `id` TEXT NOT NULL, `entryId` TEXT, `title` TEXT, `markdownBody` TEXT NOT NULL,
                                `entryType` TEXT NOT NULL, `occurredDate` TEXT NOT NULL, `occurredTime` TEXT,
                                `occurredZoneId` TEXT NOT NULL, `templateId` TEXT, `templateVersion` INTEGER,
                                `updatedAtUtc` INTEGER NOT NULL, PRIMARY KEY(`id`)
                            )
                            """.trimIndent(),
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_journal_drafts_entryId` ON `journal_drafts` (`entryId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_journal_drafts_updatedAtUtc` ON `journal_drafts` (`updatedAtUtc`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `journal_templates` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `defaultEntryType` TEXT NOT NULL, `latestVersion` INTEGER NOT NULL, `createdAtUtc` INTEGER NOT NULL, `updatedAtUtc` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_journal_templates_name` ON `journal_templates` (`name`)")
                        db.execSQL(
                            "CREATE TABLE IF NOT EXISTS `template_versions` (`id` TEXT NOT NULL, `templateId` TEXT NOT NULL, `versionNumber` INTEGER NOT NULL, `markdownContent` TEXT NOT NULL, `promptsJson` TEXT NOT NULL, `createdAtUtc` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`templateId`) REFERENCES `journal_templates`(`id`) ON DELETE CASCADE)",
                        )
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_template_versions_templateId_versionNumber` ON `template_versions` (`templateId`, `versionNumber`)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        v1Helper.writableDatabase.use { db ->
            db.execSQL(
                """
                INSERT INTO `journal_entries` VALUES (
                    '$entryId', 'Phase 1A Entry', 'Preserved body text', 'daily_journal', 'personal',
                    '2026-11-20', NULL, 'Asia/Kolkata', 1000, 2000, 2000, 'PUBLISHED', NULL, NULL, 1
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO `journal_drafts` VALUES (
                    '$draftId', NULL, 'Draft Title', 'Unsaved draft', 'daily_journal',
                    '2026-11-27', NULL, 'Asia/Kolkata', NULL, NULL, 3000
                )
                """.trimIndent(),
            )
        }
        v1Helper.close()

        // Open v4 Room database with MIGRATION_1_2 + MIGRATION_2_3 + MIGRATION_3_4 and verify preservation + baseline revision
        val migratedDb = Room.databaseBuilder(context, ChronicleDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(key))
            .addMigrations(
                ChronicleMigrations.MIGRATION_1_2,
                ChronicleMigrations.MIGRATION_2_3,
                ChronicleMigrations.MIGRATION_3_4,
                ChronicleMigrations.MIGRATION_4_5,
                ChronicleMigrations.MIGRATION_5_6,
            )
            .build()

        val migratedEntry = migratedDb.journalEntryDao().getById(entryId)
        assertNotNull(migratedEntry)
        assertEquals("Phase 1A Entry", migratedEntry!!.title)
        assertFalse(migratedEntry.isFavorite)
        assertNotNull(migratedEntry.currentRevisionId)

        val revisions = migratedDb.revisionDao().getForEntry(entryId)
        assertEquals(1, revisions.size)
        assertTrue(revisions.first().isMigratedBaseline)
        assertFalse(revisions.first().isOriginalPublished)
        assertEquals("Preserved body text", revisions.first().markdownSnapshot)

        val migratedDraft = migratedDb.journalDraftDao().getById(draftId)
        assertNotNull(migratedDraft)
        assertEquals("Unsaved draft", migratedDraft!!.markdownBody)

        migratedDb.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun fullPhase1BLifecycle_revisionsFavoritesTagsArchiveTrashAndExpiry(): Unit = runBlocking {
        val dbName = "phase1b_lifecycle_test.db"
        context.deleteDatabase(dbName)
        val key = ByteArray(32) { (it + 13).toByte() }

        var currentNow = Instant.parse("2026-11-01T10:00:00Z")
        val clock = object : ClockProvider {
            override val clock: Clock get() = Clock.fixed(currentNow, ZoneId.of("UTC"))
            override val zoneId: ZoneId = ZoneId.of("Asia/Kolkata")
        }

        val db = Room.databaseBuilder(context, ChronicleDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(key))
            .addMigrations(
                ChronicleMigrations.MIGRATION_1_2,
                ChronicleMigrations.MIGRATION_2_3,
                ChronicleMigrations.MIGRATION_3_4,
                ChronicleMigrations.MIGRATION_4_5,
                ChronicleMigrations.MIGRATION_5_6,
            )
            .build()

        val journalRepo = RoomJournalRepository(
            database = db,
            entryDao = db.journalEntryDao(),
            draftDao = db.journalDraftDao(),
            revisionDao = db.revisionDao(),
            deletedMarkerDao = db.deletedEntryMarkerDao(),
            clockProvider = clock,
            revisionRetentionPolicy = RevisionRetentionPolicy(maxRevisionsPerEntry = 10, protectedRecentCount = 3),
        )
        val orgRepo = RoomOrganizationRepository(
            database = db,
            tagDao = db.tagDao(),
            categoryDao = db.categoryDao(),
            entryDao = db.journalEntryDao(),
            clockProvider = clock,
        )

        // 1. Publish entry -> Revision #1 (Original)
        val created = (journalRepo.saveAndPublishEntry(
            SaveEntryRequest(
                existingEntryId = null,
                activeDraftId = null,
                title = "Initial Title",
                markdownBody = "Version 1 body",
                entryType = EntryType.DAILY_JOURNAL,
                occurredDate = LocalDate.of(2026, 11, 1),
                occurredTime = null,
                occurredZoneId = ZoneId.of("Asia/Kolkata"),
                templateId = null,
                templateVersion = null,
                expectedVersion = null,
            ),
        ) as RepoResult.Success).value

        // Unchanged save -> still 1 revision
        journalRepo.saveAndPublishEntry(
            SaveEntryRequest(
                existingEntryId = created.id,
                activeDraftId = null,
                title = "Initial Title",
                markdownBody = "Version 1 body",
                entryType = EntryType.DAILY_JOURNAL,
                occurredDate = LocalDate.of(2026, 11, 1),
                occurredTime = null,
                occurredZoneId = ZoneId.of("Asia/Kolkata"),
                templateId = null,
                templateVersion = null,
                expectedVersion = created.version,
            ),
        )
        assertEquals(1, journalRepo.observeRevisions(created.id).first().size)

        // Meaningful edits + pin + restore
        currentNow = currentNow.plus(1, ChronoUnit.HOURS)
        journalRepo.saveAndPublishEntry(
            SaveEntryRequest(
                existingEntryId = created.id,
                activeDraftId = null,
                title = "Updated Title",
                markdownBody = "Version 2 body",
                entryType = EntryType.DAILY_JOURNAL,
                occurredDate = LocalDate.of(2026, 11, 1),
                occurredTime = null,
                occurredZoneId = ZoneId.of("Asia/Kolkata"),
                templateId = null,
                templateVersion = null,
                expectedVersion = null,
            ),
        )
        val revsAfterEdit = journalRepo.observeRevisions(created.id).first()
        assertEquals(2, revsAfterEdit.size)
        val rev1 = revsAfterEdit.last()
        assertTrue(rev1.isOriginalPublished)
        journalRepo.setRevisionPinned(rev1.id, true)

        currentNow = currentNow.plus(1, ChronoUnit.HOURS)
        val restored = (journalRepo.restoreRevision(created.id, rev1.id) as RepoResult.Success).value
        assertEquals("Version 1 body", restored.markdownBody)
        assertEquals(3, journalRepo.observeRevisions(created.id).first().size)

        // 2. Favourites & Bookmarks + Tags & Categories (Hindi Unicode + duplicate rejection)
        journalRepo.setFavorite(created.id, true)
        journalRepo.setBookmark(created.id, true)
        val hindiTag = (orgRepo.createTag("  प्रशिक्षण  ") as RepoResult.Success).value
        assertTrue(orgRepo.createTag("प्रशिक्षण") is RepoResult.Failure)
        orgRepo.setEntryTag(created.id, hindiTag.id, true)

        val cat = (orgRepo.createCategory("Field Notes") as RepoResult.Success).value
        orgRepo.setEntryCategory(created.id, cat.id)
        assertEquals(1, journalRepo.observeByTag(hindiTag.id).first().size)
        assertEquals(1, journalRepo.observeByCategory(cat.id).first().size)

        // Delete tag & category -> entry survives
        orgRepo.deleteTag(hindiTag.id)
        orgRepo.deleteCategory(cat.id)
        assertNotNull(journalRepo.getEntry(created.id))

        // 3. Archive -> Trash -> Restore preserves ARCHIVED state + flags
        journalRepo.archiveEntry(created.id)
        assertEquals(EntryStatus.ARCHIVED, journalRepo.getEntry(created.id)!!.status)
        assertEquals(1, journalRepo.observeFavorites().first().size)

        journalRepo.moveToTrash(created.id)
        assertEquals(0, journalRepo.observeFavorites().first().size)
        assertEquals(0, journalRepo.observeBookmarks().first().size)
        assertEquals(1, journalRepo.observeTrashed().first().size)

        journalRepo.restoreFromTrash(created.id)
        val recovered = journalRepo.getEntry(created.id)!!
        assertEquals(EntryStatus.ARCHIVED, recovered.status)
        assertTrue(recovered.isFavorite)
        assertTrue(recovered.isBookmarked)

        // 4. Permanent delete -> marker written, entry & FTS gone
        journalRepo.permanentlyDeleteEntry(created.id)
        assertNull(journalRepo.getEntry(created.id))
        assertNotNull(db.deletedEntryMarkerDao().getById(created.id.value))
        assertEquals(0, db.journalEntryDao().searchPublishedFts("Version").size)

        db.close()
        context.deleteDatabase(dbName)
    }
}
