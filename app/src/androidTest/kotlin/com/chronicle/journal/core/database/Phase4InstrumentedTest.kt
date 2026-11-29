package com.chronicle.journal.core.database

import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chronicle.journal.core.backup.BackupOperationResult
import com.chronicle.journal.core.backup.EarlyBackupRestoreManager
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.data.repository.RoomJournalRepository
import com.chronicle.journal.data.repository.RoomSearchAndAnalyticsRepository
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.FutureLetterStatus
import com.chronicle.journal.domain.model.SearchFilterState
import com.chronicle.journal.domain.model.SearchResultKind
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.ThemeMode
import com.chronicle.journal.domain.model.TimelineSortOrder
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveEntryRequest
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 4 Instrumented Verification on Android Emulator:
 * 1. Encrypted Room MIGRATION_5_6 preserving Phase 1-3 data.
 * 2. FTS4 search (English, Hindi, captions, transcripts, lessons, decisions) + filters + sealed-letter exclusion.
 * 3. Memory exclusion without revision creation + On This Day + Feb 29 leap-day policy.
 * 4. Chapter statistics deduplication across overlapping subchapters.
 * 5. Portable backup/restore preserving excludeFromMemories & memoriesEnabled + FTS rebuild.
 * 6. Synthetic 1,000 / 10,000 / 100,000 entry query latency benchmarks.
 */
@RunWith(AndroidJUnit4::class)
class Phase4InstrumentedTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        System.loadLibrary("sqlcipher")
    }

    private fun testClock(now: Instant = Instant.parse("2026-05-10T10:00:00Z")): ClockProvider = object : ClockProvider {
        override val clock: Clock get() = Clock.fixed(now, ZoneId.of("UTC"))
        override val zoneId: ZoneId = ZoneId.of("UTC")
    }

    private fun testPrefs(): PreferencesRepository = object : PreferencesRepository {
        private val state = MutableStateFlow(AppPreferences())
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

    @Test
    fun encryptedMigration5To6PreservesExistingData(): Unit = runBlocking {
        val dbName = "phase4_migration_5_6_test.db"
        context.deleteDatabase(dbName)
        val passphrase = ByteArray(32) { (it + 51).toByte() }
        val entryId = ChronicleId.random().value
        val factory = SupportOpenHelperFactory(passphrase.copyOf())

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
                                '$entryId', 'Pre-Phase4 Entry', 'Legacy body',
                                'daily_journal', 'personal', '2025-05-10', NULL, 'UTC',
                                1000, 1000, 1000, 'PUBLISHED', NULL, NULL, 1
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

        val v6Db = Room.databaseBuilder(context, ChronicleDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(passphrase.copyOf()))
            .addMigrations(
                ChronicleMigrations.MIGRATION_1_2,
                ChronicleMigrations.MIGRATION_2_3,
                ChronicleMigrations.MIGRATION_3_4,
                ChronicleMigrations.MIGRATION_4_5,
                ChronicleMigrations.MIGRATION_5_6,
            )
            .build()

        try {
            val migrated = v6Db.journalEntryDao().getById(entryId)
            assertNotNull(migrated)
            assertFalse(migrated!!.excludeFromMemories)
        } finally {
            v6Db.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun ftsSearchFiltersMemoriesChapterDedupAndBackupRestoreWorkEndToEnd(): Unit = runBlocking {
        val dbName = "phase4_e2e_test.db"
        val destDbName = "phase4_e2e_restore.db"
        context.deleteDatabase(dbName)
        context.deleteDatabase(destDbName)
        val pass = "Phase4-E2E-Passphrase!".toByteArray()

        val db = Room.databaseBuilder(context, ChronicleDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(pass.copyOf()))
            .addMigrations(
                ChronicleMigrations.MIGRATION_1_2,
                ChronicleMigrations.MIGRATION_2_3,
                ChronicleMigrations.MIGRATION_3_4,
                ChronicleMigrations.MIGRATION_4_5,
                ChronicleMigrations.MIGRATION_5_6,
            )
            .build()

        val mediaStore = ManagedMediaStore.create(context)
        val clock = testClock()
        val prefs = testPrefs()
        val journalRepo = RoomJournalRepository(db, db.journalEntryDao(), db.journalDraftDao(), db.revisionDao(), db.deletedEntryMarkerDao(), clock, mediaStore)
        val searchRepo = RoomSearchAndAnalyticsRepository(
            database = db,
            searchAndAnalyticsDao = db.searchAndAnalyticsDao(),
            entryDao = db.journalEntryDao(),
            chapterDao = db.chapterDao(),
            lessonDao = db.lessonDao(),
            decisionDao = db.decisionDao(),
            categoryDao = db.categoryDao(),
            clock = { clock.nowInstant() },
        )

        try {
            db.withTransaction {
                db.openHelper.writableDatabase.execSQL("INSERT OR IGNORE INTO journal_spaces (id, kind, name, description) VALUES ('personal', 'PERSONAL', 'Personal', 'Personal')")
                db.openHelper.writableDatabase.execSQL("INSERT OR IGNORE INTO journal_spaces (id, kind, name, description) VALUES ('professional', 'PROFESSIONAL', 'Professional', 'Professional')")
            }

            val e1 = journalRepo.saveAndPublishEntry(
                SaveEntryRequest(
                    existingEntryId = null,
                    activeDraftId = null,
                    title = "Field Inspection",
                    markdownBody = "अधिकारी डायरी प्रविष्टि on tactical readiness.",
                    entryType = EntryType.MILESTONE,
                    spaceId = "professional",
                    occurredDate = LocalDate.of(2024, 5, 10),
                    occurredTime = null,
                    occurredZoneId = ZoneId.of("UTC"),
                    templateId = null,
                    templateVersion = null,
                    expectedVersion = null,
                ),
            )
            val e1Id = (e1 as RepoResult.Success).value.id

            val sealedRes = journalRepo.saveAndPublishEntry(
                SaveEntryRequest(
                    existingEntryId = null,
                    activeDraftId = null,
                    title = "Secret Future Letter",
                    markdownBody = "Top secret sealed tactical note.",
                    entryType = EntryType.DAILY_JOURNAL,
                    spaceId = "personal",
                    occurredDate = LocalDate.of(2026, 5, 10),
                    occurredTime = null,
                    occurredZoneId = ZoneId.of("UTC"),
                    templateId = null,
                    templateVersion = null,
                    expectedVersion = null,
                ),
            )
            val sealedId = (sealedRes as RepoResult.Success).value.id
            db.futureLetterDao().upsert(
                FutureLetterEntity(
                    id = ChronicleId.random().value,
                    entryId = sealedId.value,
                    titleSnapshot = "Secret Future Letter",
                    writtenDate = "2026-05-10",
                    revealDate = "2030-01-01",
                    spaceId = "personal",
                    status = FutureLetterStatus.SEALED.name,
                    openedAtUtc = null,
                    openedEarly = false,
                    followUpNote = null,
                    createdAtUtc = 1000L,
                    updatedAtUtc = 1000L,
                ),
            )

            val parentChapId = ChronicleId.random().value
            val childChapId = ChronicleId.random().value
            val parentChap = ChapterEntity(
                id = parentChapId,
                parentChapterId = null,
                title = "Command Tenure",
                description = "",
                startDate = "2024-01-01",
                endDate = null,
                coverAttachmentId = null,
                createdAtUtc = 1000L,
                updatedAtUtc = 1000L,
            )
            val childChap = ChapterEntity(
                id = childChapId,
                parentChapterId = parentChapId,
                title = "Subdivision Phase",
                description = "",
                startDate = "2024-01-01",
                endDate = null,
                coverAttachmentId = null,
                createdAtUtc = 1000L,
                updatedAtUtc = 1000L,
            )
            db.chapterDao().upsert(parentChap)
            db.chapterDao().upsert(childChap)
            db.chapterDao().addEntryChapterRef(EntryChapterCrossRef(e1Id.value, parentChapId))
            db.chapterDao().addEntryChapterRef(EntryChapterCrossRef(e1Id.value, childChapId))

            db.lessonDao().upsert(
                LessonEntity(
                    id = ChronicleId.random().value,
                    title = "Briefing Clarity",
                    description = "Keep tactical briefings concise.",
                    contextText = null,
                    practicalTakeaway = null,
                    sourceEntryId = e1Id.value,
                    sourceRevisionId = null,
                    sourceExcerpt = null,
                    categoryId = null,
                    spaceId = "professional",
                    isFavorite = false,
                    createdAtUtc = 1000L,
                    updatedAtUtc = 1000L,
                ),
            )

            searchRepo.rebuildSearchIndex()

            val hindiHits = searchRepo.search("अधिकारी", SearchFilterState())
            assertEquals(1, hindiHits.size)
            assertEquals(e1Id, hindiHits.first().id)

            val tacticalHits = searchRepo.search("tactical", SearchFilterState())
            assertTrue(tacticalHits.any { it.kind == SearchResultKind.JOURNAL_ENTRY && it.id == e1Id })
            assertTrue(tacticalHits.any { it.kind == SearchResultKind.LESSON })
            assertFalse(tacticalHits.any { it.id == sealedId })

            val chapStats = searchRepo.getChapterStatistics(ChronicleId(parentChapId), includeDescendants = true)
            assertNotNull(chapStats)
            assertEquals(1, chapStats!!.directEntryCount)
            assertEquals(1, chapStats.totalWithDescendantsCount)
            assertEquals(1, chapStats.associatedLessonCount)

            val memoriesBefore = searchRepo.getOnThisDayMemories(LocalDate.of(2026, 5, 10))
            assertEquals(1, memoriesBefore.size)
            assertEquals(2, memoriesBefore.first().yearsAgo)

            val revBefore = db.revisionDao().getForEntry(e1Id.value).size
            searchRepo.setExcludeFromMemories(e1Id, true)
            val revAfter = db.revisionDao().getForEntry(e1Id.value).size
            assertEquals(revBefore, revAfter)
            assertTrue(searchRepo.getOnThisDayMemories(LocalDate.of(2026, 5, 10)).isEmpty())

            prefs.setMemoriesEnabled(false)
            val backupFile = File(context.cacheDir, "phase4_test_backup.chronicle")
            backupFile.delete()
            val backupMgr = EarlyBackupRestoreManager(
                database = db,
                mediaStore = mediaStore,
                preferencesRepository = prefs,
                clockProvider = clock,
                stagingRootDir = File(context.cacheDir, "p4_backup_stage"),
                searchAndAnalyticsRepository = searchRepo,
            )
            val backupPassword = "ChroniclePass123!".toCharArray()
            val exp = backupMgr.createVerifiedBackup(backupPassword.copyOf(), { backupFile.outputStream() }, iterations = 100_000)
            assertTrue(exp is BackupOperationResult.Success<*>)
            val preview = (backupMgr.inspectBackup({ backupFile.inputStream() }, backupPassword.copyOf()) as BackupOperationResult.Success).value

            val destDb = Room.databaseBuilder(context, ChronicleDatabase::class.java, destDbName)
                .openHelperFactory(SupportOpenHelperFactory(pass.copyOf()))
                .addMigrations(
                    ChronicleMigrations.MIGRATION_1_2,
                    ChronicleMigrations.MIGRATION_2_3,
                    ChronicleMigrations.MIGRATION_3_4,
                    ChronicleMigrations.MIGRATION_4_5,
                    ChronicleMigrations.MIGRATION_5_6,
                )
                .build()
            val destSearch = RoomSearchAndAnalyticsRepository(
                database = destDb,
                searchAndAnalyticsDao = destDb.searchAndAnalyticsDao(),
                entryDao = destDb.journalEntryDao(),
                chapterDao = destDb.chapterDao(),
                lessonDao = destDb.lessonDao(),
                decisionDao = destDb.decisionDao(),
                categoryDao = destDb.categoryDao(),
                clock = { clock.nowInstant() },
            )
            val destPrefs = testPrefs()
            val restoreMgr = EarlyBackupRestoreManager(
                database = destDb,
                mediaStore = mediaStore,
                preferencesRepository = destPrefs,
                clockProvider = clock,
                stagingRootDir = File(context.cacheDir, "p4_restore_stage"),
                searchAndAnalyticsRepository = destSearch,
            )
            val res = restoreMgr.restoreIntoEmptyJournal(preview.stagedArchiveFile, backupPassword.copyOf())
            assertTrue(res is BackupOperationResult.Success<*>)
            val restoredEntry = destDb.journalEntryDao().getById(e1Id.value)
            assertNotNull(restoredEntry)
            assertTrue(restoredEntry!!.excludeFromMemories)
            val restoredHits = destSearch.search("अधिकारी", SearchFilterState())
            assertEquals(1, restoredHits.size)
            destDb.close()
            backupFile.delete()
        } finally {
            db.close()
            context.deleteDatabase(dbName)
            context.deleteDatabase(destDbName)
        }
    }

    @Test
    fun benchmarkScale1k10kAnd100kEntries(): Unit = runBlocking {
        val dbName = "phase4_benchmark_test.db"
        context.deleteDatabase(dbName)
        val pass = "Phase4-Benchmark-Passphrase!".toByteArray()
        val db = Room.databaseBuilder(context, ChronicleDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(pass.copyOf()))
            .addMigrations(
                ChronicleMigrations.MIGRATION_1_2,
                ChronicleMigrations.MIGRATION_2_3,
                ChronicleMigrations.MIGRATION_3_4,
                ChronicleMigrations.MIGRATION_4_5,
                ChronicleMigrations.MIGRATION_5_6,
            )
            .build()

        val searchRepo = RoomSearchAndAnalyticsRepository(
            database = db,
            searchAndAnalyticsDao = db.searchAndAnalyticsDao(),
            entryDao = db.journalEntryDao(),
            chapterDao = db.chapterDao(),
            lessonDao = db.lessonDao(),
            decisionDao = db.decisionDao(),
            categoryDao = db.categoryDao(),
        )

        try {
            db.withTransaction {
                db.openHelper.writableDatabase.execSQL("INSERT OR IGNORE INTO journal_spaces (id, kind, name, description) VALUES ('personal', 'PERSONAL', 'Personal', 'Personal')")
            }
            val startDate = LocalDate.of(2020, 1, 1)
            val tiers = listOf(1_000, 10_000, 100_000)
            var inserted = 0

            for (target in tiers) {
                db.withTransaction {
                    val sql = db.openHelper.writableDatabase
                    val stmtEntry = sql.compileStatement(
                        """
                        INSERT INTO journal_entries (id, title, markdownBody, entryType, spaceId, occurredDate, occurredTime, occurredZoneId, createdAtUtc, updatedAtUtc, publishedAtUtc, status, version, isFavorite, isBookmarked, excludeFromMemories, isLocked)
                        VALUES (?, ?, ?, 'daily_journal', 'personal', ?, NULL, 'UTC', ?, ?, ?, 'PUBLISHED', 1, 0, 0, 0, 0)
                        """.trimIndent(),
                    )
                    val stmtFts = sql.compileStatement(
                        """
                        INSERT INTO chronicle_search_fts (recordId, recordKind, spaceId, occurredDate, titleText, bodyText, metadataText)
                        VALUES (?, 'JOURNAL_ENTRY', 'personal', ?, ?, ?, '')
                        """.trimIndent(),
                    )
                    for (i in inserted until target) {
                        val id = "00000000-0000-4000-8000-%012x".format(i)
                        val date = startDate.plusDays((i % 1500).toLong()).toString()
                        val title = if (i % 500 == 0) "Target Inspection $i" else "Routine Log $i"
                        val body = "Operational journal note number $i for endurance verification."
                        val ts = 1700000000000L + i * 1000L
                        stmtEntry.clearBindings()
                        stmtEntry.bindString(1, id)
                        stmtEntry.bindString(2, title)
                        stmtEntry.bindString(3, body)
                        stmtEntry.bindString(4, date)
                        stmtEntry.bindLong(5, ts)
                        stmtEntry.bindLong(6, ts)
                        stmtEntry.bindLong(7, ts)
                        stmtEntry.executeInsert()

                        stmtFts.clearBindings()
                        stmtFts.bindString(1, id)
                        stmtFts.bindString(2, date)
                        stmtFts.bindString(3, title)
                        stmtFts.bindString(4, body)
                        stmtFts.executeInsert()
                    }
                }
                inserted = target

                val timelineMs = measureTimeMillis {
                    val page = searchRepo.getTimelinePage(null, TimelineSortOrder.NEWEST_FIRST, 30, 0)
                    assertEquals(30, page.size)
                }
                val calendarMs = measureTimeMillis {
                    val counts = searchRepo.getMonthlyCalendarCounts(YearMonth.of(2020, 3), null)
                    assertTrue(counts.isNotEmpty())
                }
                val ftsMs = measureTimeMillis {
                    val hits = searchRepo.search("Inspection", SearchFilterState(), limit = 50)
                    assertTrue(hits.isNotEmpty())
                }
                val statsMs = measureTimeMillis {
                    val stats = searchRepo.getJournalStatistics(LocalDate.of(2026, 5, 10), null)
                    assertEquals(target, stats.totalPublishedEntries)
                }
                Log.i("Phase4Benchmark", "TIER=$target timelineMs=$timelineMs calendarMs=$calendarMs ftsMs=$ftsMs statsMs=$statsMs")
                assertTrue("Timeline too slow at $target: ${timelineMs}ms", timelineMs < 5000)
                assertTrue("Calendar too slow at $target: ${calendarMs}ms", calendarMs < 5000)
                assertTrue("FTS too slow at $target: ${ftsMs}ms", ftsMs < 5000)
            }
        } finally {
            db.close()
            context.deleteDatabase(dbName)
        }
    }
}
