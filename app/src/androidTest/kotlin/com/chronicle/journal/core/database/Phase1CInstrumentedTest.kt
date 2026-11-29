package com.chronicle.journal.core.database

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chronicle.journal.core.backup.BackupOperationResult
import com.chronicle.journal.core.backup.EarlyBackupRestoreManager
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.core.security.KeyWrappingBackend
import com.chronicle.journal.core.security.WrappedKeyStorage
import com.chronicle.journal.data.repository.RoomChapterRepository
import com.chronicle.journal.data.repository.RoomCollectionRepository
import com.chronicle.journal.data.repository.RoomJournalRepository
import com.chronicle.journal.data.repository.RoomOrganizationRepository
import com.chronicle.journal.data.repository.RoomSpaceRepository
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.ThemeMode
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveEntryRequest
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Physical-device verification suite for Phase 1C:
 * 1. Encrypted Room MIGRATION_1_2 + MIGRATION_2_3 preserving existing data and seeding spaces.
 * 2. Chapters, overlapping chapter membership, subchapters, collections, spaces, and encrypted cover photos.
 * 3. Early portable backup & device-independent empty-destination recovery (across different SQLCipher keys
 *    and different media wrapping keys) plus non-empty destination rejection.
 */
@RunWith(AndroidJUnit4::class)
class Phase1CInstrumentedTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        System.loadLibrary("sqlcipher")
    }

    private fun seedSpacesCallback() = object : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            super.onCreate(db)
            ChronicleMigrations.seedDefaultSpaces(db)
        }
    }

    private fun testMediaStore(dir: File, wrapByte: Byte): ManagedMediaStore {
        val backend = object : KeyWrappingBackend {
            override fun wrapKey(rawDek: ByteArray): ByteArray =
                rawDek.map { (it.toInt() xor wrapByte.toInt()).toByte() }.toByteArray()

            override fun unwrapKey(wrappedBlob: ByteArray): ByteArray =
                wrappedBlob.map { (it.toInt() xor wrapByte.toInt()).toByte() }.toByteArray()
        }
        val storage = object : WrappedKeyStorage {
            private var stored: ByteArray? = null
            override fun exists(): Boolean = stored != null
            override fun read(): ByteArray? = stored?.copyOf()
            override fun write(bytes: ByteArray) { stored = bytes.copyOf() }
        }
        return ManagedMediaStore(dir, backend, storage)
    }

    @Test
    fun encryptedMigrationToV3_preservesDataAndSeedsSpaces(): Unit = runBlocking {
        val dbName = "phase1c_migration_2_3_test.db"
        context.deleteDatabase(dbName)
        val key = ByteArray(32) { (it + 19).toByte() }
        val factory = SupportOpenHelperFactory(key)

        val entryId = ChronicleId.random().value
        val draftId = ChronicleId.random().value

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
                        db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS `journal_entries_fts` USING FTS4(`title` TEXT, `markdownBody` TEXT, tokenize=unicode61, content=`journal_entries`)")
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
                        db.execSQL("CREATE TABLE IF NOT EXISTS `journal_templates` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `defaultEntryType` TEXT NOT NULL, `latestVersion` INTEGER NOT NULL, `createdAtUtc` INTEGER NOT NULL, `updatedAtUtc` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_journal_templates_name` ON `journal_templates` (`name`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `template_versions` (`id` TEXT NOT NULL, `templateId` TEXT NOT NULL, `versionNumber` INTEGER NOT NULL, `markdownContent` TEXT NOT NULL, `promptsJson` TEXT NOT NULL, `createdAtUtc` INTEGER NOT NULL, PRIMARY KEY(`id`), FOREIGN KEY(`templateId`) REFERENCES `journal_templates`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)")
                        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_template_versions_templateId_versionNumber` ON `template_versions` (`templateId`, `versionNumber`)")

                        db.execSQL(
                            """
                            INSERT INTO journal_entries VALUES (
                                '$entryId', 'Pre-1C Entry', 'Legacy content before spaces',
                                'DAILY_JOURNAL', 'personal', '2026-11-20', NULL, 'UTC',
                                1000, 1000, 1000, 'PUBLISHED', NULL, NULL, 1
                            )
                            """.trimIndent(),
                        )
                        db.execSQL(
                            """
                            INSERT INTO journal_drafts VALUES (
                                '$draftId', NULL, 'Legacy Draft', 'Draft body',
                                'DAILY_JOURNAL', '2026-11-20', NULL, 'UTC', NULL, NULL, 1000
                            )
                            """.trimIndent(),
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build(),
        )
        v1Helper.writableDatabase.close()
        v1Helper.close()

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

        val spaces = db.spaceDao().getAll()
        assertEquals(setOf("personal", "professional"), spaces.map { it.id }.toSet())

        val migratedEntry = db.journalEntryDao().getById(entryId)
        assertNotNull(migratedEntry)
        assertEquals("personal", migratedEntry?.spaceId)

        val migratedDraft = db.journalDraftDao().getById(draftId)
        assertNotNull(migratedDraft)
        assertEquals("personal", migratedDraft?.spaceId)

        db.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun portableBackupAndEmptyDestinationRecovery_worksAcrossDifferentKeysAndRejectsNonEmpty(): Unit = runBlocking {
        val sourceDbName = "phase1c_source_backup.db"
        val destDbName = "phase1c_dest_restore.db"
        val nonEmptyDbName = "phase1c_nonempty_restore.db"
        context.deleteDatabase(sourceDbName)
        context.deleteDatabase(destDbName)
        context.deleteDatabase(nonEmptyDbName)

        val sourceMediaDir = File(context.filesDir, "test_media_source_1c").apply { deleteRecursively(); mkdirs() }
        val destMediaDir = File(context.filesDir, "test_media_dest_1c").apply { deleteRecursively(); mkdirs() }
        val sourceStageDir = File(context.cacheDir, "test_stage_source_1c").apply { deleteRecursively(); mkdirs() }
        val destStageDir = File(context.cacheDir, "test_stage_dest_1c").apply { deleteRecursively(); mkdirs() }
        val backupFile = File(context.cacheDir, "phase1c_test.chronicle").apply { delete() }

        val sourceKey = ByteArray(32) { (it + 3).toByte() }
        val destKey = ByteArray(32) { (it + 77).toByte() }
        val clock = object : ClockProvider {
            override val clock: Clock = Clock.fixed(Instant.parse("2026-11-29T08:00:00Z"), ZoneId.of("UTC"))
            override val zoneId: ZoneId = ZoneId.of("UTC")
        }

        val sourceDb = Room.databaseBuilder(context, ChronicleDatabase::class.java, sourceDbName)
            .openHelperFactory(SupportOpenHelperFactory(sourceKey))
            .addMigrations(ChronicleMigrations.MIGRATION_1_2, ChronicleMigrations.MIGRATION_2_3)
            .addCallback(seedSpacesCallback())
            .build()
        val sourceMedia = testMediaStore(sourceMediaDir, 0x3A)
        val sourcePrefs = object : PreferencesRepository {
            private val state = MutableStateFlow(AppPreferences(selectedSpaceFilter = SpaceFilter.PROFESSIONAL))
            override val preferences: Flow<AppPreferences> = state
            override suspend fun setThemeMode(mode: ThemeMode) { state.value = state.value.copy(themeMode = mode) }
            override suspend fun setDynamicColorEnabled(enabled: Boolean) { state.value = state.value.copy(dynamicColorEnabled = enabled) }
            override suspend fun setDefaultEditorMode(mode: EditorMode) { state.value = state.value.copy(defaultEditorMode = mode) }
            override suspend fun setTrashRetentionDays(days: Int?) { state.value = state.value.copy(trashRetentionDays = days) }
            override suspend fun setSelectedSpaceFilter(filter: SpaceFilter) { state.value = state.value.copy(selectedSpaceFilter = filter) }
            override suspend fun setLocationTaggingEnabled(enabled: Boolean) { state.value = state.value.copy(locationTaggingEnabled = enabled) }
            override suspend fun setPreferPreciseLocation(enabled: Boolean) { state.value = state.value.copy(preferPreciseLocation = enabled) }
            override suspend fun setDefaultPlaybackSpeed(speed: Float) { state.value = state.value.copy(defaultPlaybackSpeed = speed) }
            override suspend fun setPreferredTranscriptionLanguage(language: String) { state.value = state.value.copy(preferredTranscriptionLanguage = language) }
            override suspend fun setMemoriesEnabled(enabled: Boolean) { state.value = state.value.copy(memoriesEnabled = enabled) }
        }

        val journalRepo = RoomJournalRepository(
            sourceDb,
            sourceDb.journalEntryDao(),
            sourceDb.journalDraftDao(),
            sourceDb.revisionDao(),
            sourceDb.deletedEntryMarkerDao(),
            clock,
        )
        val chapterRepo = RoomChapterRepository(sourceDb, sourceDb.chapterDao(), sourceDb.attachmentDao(), sourceMedia, clock)
        val collectionRepo = RoomCollectionRepository(sourceDb.collectionDao(), clock)
        val orgRepo = RoomOrganizationRepository(sourceDb, sourceDb.tagDao(), sourceDb.categoryDao(), sourceDb.journalEntryDao(), clock)
        val spaceRepo = RoomSpaceRepository(sourceDb.spaceDao())

        assertEquals(2, spaceRepo.observeSpaces().first().size)

        val parentRes = chapterRepo.createChapter("Training Academy", "Initial phase", LocalDate.of(2025, 1, 1), LocalDate.of(2025, 12, 31), null)
        val parentChapter = (parentRes as RepoResult.Success).value
        val subRes = chapterRepo.createChapter("Field Module", "Subchapter", LocalDate.of(2025, 6, 1), null, parentChapter.id)
        val subChapter = (subRes as RepoResult.Success).value

        val cycleAttempt = chapterRepo.updateChapter(parentChapter.id, parentChapter.title, parentChapter.description, parentChapter.startDate, parentChapter.endDate, subChapter.id)
        assertTrue(cycleAttempt is RepoResult.Failure)

        val bmp = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        val pngBytes = ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val coverRes = chapterRepo.setChapterCover(parentChapter.id, { ByteArrayInputStream(pngBytes) }, "image/png")
        assertTrue(coverRes is RepoResult.Success)
        val coverId = (coverRes as RepoResult.Success).value.coverAttachmentId
        assertNotNull(coverId)

        val e1 = (journalRepo.saveAndPublishEntry(
            SaveEntryRequest(
                existingEntryId = null,
                activeDraftId = null,
                title = "Personal Reflection",
                markdownBody = "Quiet morning walk.",
                entryType = EntryType.DAILY_JOURNAL,
                spaceId = "personal",
                occurredDate = LocalDate.of(2025, 7, 10),
                occurredTime = null,
                occurredZoneId = ZoneId.of("UTC"),
                templateId = null,
                templateVersion = null,
                expectedVersion = null,
            ),
        ) as RepoResult.Success).value

        val e2 = (journalRepo.saveAndPublishEntry(
            SaveEntryRequest(
                existingEntryId = null,
                activeDraftId = null,
                title = "Leadership Note",
                markdownBody = "Team briefing lessons.",
                entryType = EntryType.PROFESSIONAL_REFLECTION,
                spaceId = "professional",
                occurredDate = LocalDate.of(2025, 7, 12),
                occurredTime = null,
                occurredZoneId = ZoneId.of("UTC"),
                templateId = null,
                templateVersion = null,
                expectedVersion = null,
            ),
        ) as RepoResult.Success).value

        chapterRepo.setEntryChapter(e1.id, parentChapter.id, true)
        chapterRepo.setEntryChapter(e1.id, subChapter.id, true)
        chapterRepo.setEntryChapter(e2.id, parentChapter.id, true)

        val col = (collectionRepo.createCollection("Core Values", "Key takeaways") as RepoResult.Success).value
        collectionRepo.setEntryCollection(e1.id, col.id, true)
        val tag = (orgRepo.createTag("Discipline") as RepoResult.Success).value
        orgRepo.setEntryTag(e1.id, tag.id, true)

        val sourceManager = EarlyBackupRestoreManager(sourceDb, sourceMedia, sourcePrefs, clock, sourceStageDir)
        val password = "Portable-Recovery-Password-2026".toCharArray()
        val exportResult = sourceManager.createVerifiedBackup(
            password = password.copyOf(),
            openDestinationStream = { backupFile.outputStream() },
            iterations = 100_000,
        )
        assertTrue("Backup failed: $exportResult", exportResult is BackupOperationResult.Success)

        val inspectBad = sourceManager.inspectBackup({ backupFile.inputStream() }, "wrong".toCharArray())
        assertTrue(inspectBad is BackupOperationResult.Failure)

        val inspectGood = sourceManager.inspectBackup({ backupFile.inputStream() }, password.copyOf())
        assertTrue(inspectGood is BackupOperationResult.Success)
        val preview = (inspectGood as BackupOperationResult.Success).value
        assertEquals(2, preview.manifest.entityCounts["entries"])
        assertEquals(2, preview.manifest.entityCounts["chapters"])
        assertEquals(1, preview.manifest.attachmentCount)

        // Non-empty destination must reject restore without overwriting
        val nonEmptyDb = Room.databaseBuilder(context, ChronicleDatabase::class.java, nonEmptyDbName)
            .openHelperFactory(SupportOpenHelperFactory(destKey))
            .addMigrations(ChronicleMigrations.MIGRATION_1_2, ChronicleMigrations.MIGRATION_2_3)
            .addCallback(seedSpacesCallback())
            .build()
        val nonEmptyJournal = RoomJournalRepository(
            nonEmptyDb,
            nonEmptyDb.journalEntryDao(),
            nonEmptyDb.journalDraftDao(),
            nonEmptyDb.revisionDao(),
            nonEmptyDb.deletedEntryMarkerDao(),
            clock,
        )
        nonEmptyJournal.saveAndPublishEntry(
            SaveEntryRequest(
                existingEntryId = null,
                activeDraftId = null,
                title = "Existing Entry Must Stay",
                markdownBody = "Do not overwrite",
                entryType = EntryType.DAILY_JOURNAL,
                occurredDate = LocalDate.of(2026, 1, 1),
                occurredTime = null,
                occurredZoneId = ZoneId.of("UTC"),
                templateId = null,
                templateVersion = null,
                expectedVersion = null,
            ),
        )
        val nonEmptyManager = EarlyBackupRestoreManager(
            nonEmptyDb,
            testMediaStore(destMediaDir, 0x5C),
            sourcePrefs,
            clock,
            destStageDir,
        )
        val rejected = nonEmptyManager.restoreIntoEmptyJournal(preview.stagedArchiveFile, password.copyOf())
        assertTrue(rejected is BackupOperationResult.Failure)
        assertEquals(1, nonEmptyDb.journalEntryDao().countAll())
        nonEmptyDb.close()

        // Restore into genuinely empty destination with DIFFERENT SQLCipher key & media wrapping key
        val destDb = Room.databaseBuilder(context, ChronicleDatabase::class.java, destDbName)
            .openHelperFactory(SupportOpenHelperFactory(destKey))
            .addMigrations(ChronicleMigrations.MIGRATION_1_2, ChronicleMigrations.MIGRATION_2_3)
            .addCallback(seedSpacesCallback())
            .build()
        val destMedia = testMediaStore(destMediaDir, 0x5C)
        val destManager = EarlyBackupRestoreManager(destDb, destMedia, sourcePrefs, clock, destStageDir)
        val restored = destManager.restoreIntoEmptyJournal(preview.stagedArchiveFile, password.copyOf())
        assertTrue("Restore failed: $restored", restored is BackupOperationResult.Success)

        val destJournal = RoomJournalRepository(
            destDb,
            destDb.journalEntryDao(),
            destDb.journalDraftDao(),
            destDb.revisionDao(),
            destDb.deletedEntryMarkerDao(),
            clock,
        )
        val destChapters = RoomChapterRepository(destDb, destDb.chapterDao(), destDb.attachmentDao(), destMedia, clock)

        val restoredEntries = destJournal.observeAllPublished(spaceId = null).first()
        assertEquals(2, restoredEntries.size)
        assertEquals(1, destJournal.observeAllPublished(spaceId = "personal").first().size)
        assertEquals(1, destJournal.observeAllPublished(spaceId = "professional").first().size)

        val restoredParent = destChapters.getChapter(parentChapter.id)
        assertNotNull(restoredParent)
        assertEquals("Training Academy", restoredParent?.title)
        val restoredAtt = restoredParent?.coverAttachmentId?.let { destChapters.getCoverAttachment(it) }
        assertNotNull(restoredAtt)
        val restoredThumb = restoredAtt?.let { destChapters.readCoverThumbnailBytes(it) }
        assertNotNull(restoredThumb)
        assertTrue((restoredThumb?.size ?: 0) > 0)

        destChapters.deleteChapter(parentChapter.id)
        val orphanSub = destChapters.getChapter(subChapter.id)
        assertNotNull(orphanSub)
        assertNull(orphanSub?.parentChapterId)
        assertEquals(2, destJournal.observeAllPublished(spaceId = null).first().size)

        sourceDb.close()
        destDb.close()
        sourceMediaDir.deleteRecursively()
        destMediaDir.deleteRecursively()
        sourceStageDir.deleteRecursively()
        destStageDir.deleteRecursively()
        backupFile.delete()
        context.deleteDatabase(sourceDbName)
        context.deleteDatabase(destDbName)
        context.deleteDatabase(nonEmptyDbName)
    }
}
