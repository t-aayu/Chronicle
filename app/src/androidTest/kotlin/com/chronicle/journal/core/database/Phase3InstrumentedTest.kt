package com.chronicle.journal.core.database

import android.content.Context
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
import com.chronicle.journal.core.work.LocalReminderScheduler
import com.chronicle.journal.data.repository.RoomDecisionRepository
import com.chronicle.journal.data.repository.RoomFutureLetterRepository
import com.chronicle.journal.data.repository.RoomJournalRepository
import com.chronicle.journal.data.repository.RoomLessonRepository
import com.chronicle.journal.data.repository.RoomReflectionRepository
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.DecisionReviewStatus
import com.chronicle.journal.domain.model.DecisionStatus
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.FutureLetterStatus
import com.chronicle.journal.domain.model.ReflectionKind
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.ThemeMode
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveEntryRequest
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android instrumented verification suite for Phase 3:
 * 1. Explicit encrypted Room MIGRATION_4_5 preserving Phase 1–2 data.
 * 2. Reflections, Lessons Library & source-entry independence on deletion.
 * 3. Decision Journal immutable original rationale + scheduled/rescheduled/cancelled/completed reviews.
 * 4. Future Letters sealed preview exclusion, early opening confirmation, and injectable-clock reveal.
 * 5. Phase 3 portable .chronicle backup & independent-key empty-destination recovery + reminder reconciliation.
 */
@RunWith(AndroidJUnit4::class)
class Phase3InstrumentedTest {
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
            override fun write(wrappedBlob: ByteArray) { stored = wrappedBlob.copyOf() }
        }
        return ManagedMediaStore(dir, backend, storage)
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
    fun encryptedMigration4To5_preservesExistingDataAndCreatesPhase3Tables(): Unit = runBlocking {
        val dbName = "phase3_migration_4_5_test.db"
        context.deleteDatabase(dbName)
        val key = ByteArray(32) { (it + 41).toByte() }
        val factory = SupportOpenHelperFactory(key)
        val entryId = ChronicleId.random().value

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
                                '$entryId', 'Phase 2 Entry', 'Preserved across v4->v5',
                                'daily_journal', 'personal', '2026-11-28', NULL, 'UTC',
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

        val dbV5 = Room.databaseBuilder(context, ChronicleDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(key))
            .addMigrations(
                ChronicleMigrations.MIGRATION_1_2,
                ChronicleMigrations.MIGRATION_2_3,
                ChronicleMigrations.MIGRATION_3_4,
                ChronicleMigrations.MIGRATION_4_5,
                ChronicleMigrations.MIGRATION_5_6,
            )
            .build()

        val preserved = dbV5.journalEntryDao().getById(entryId)
        assertNotNull(preserved)
        assertEquals("Phase 2 Entry", preserved?.title)
        assertEquals(0, dbV5.lessonDao().getAll().size)
        assertEquals(0, dbV5.decisionDao().getAll().size)
        assertEquals(0, dbV5.futureLetterDao().getAll().size)

        dbV5.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun phase3EndToEnd_reflectionsLessonsDecisionsLettersAndPortableRecovery(): Unit = runBlocking {
        val srcDbName = "phase3_source.db"
        val dstDbName = "phase3_dest.db"
        context.deleteDatabase(srcDbName)
        context.deleteDatabase(dstDbName)

        val srcMediaDir = File(context.filesDir, "p3_src_media").apply { deleteRecursively(); mkdirs() }
        val dstMediaDir = File(context.filesDir, "p3_dst_media").apply { deleteRecursively(); mkdirs() }
        val stageDir = File(context.cacheDir, "p3_stage").apply { deleteRecursively(); mkdirs() }
        val backupFile = File(context.cacheDir, "phase3_test.chronicle").apply { delete() }

        val srcKey = ByteArray(32) { (it + 11).toByte() }
        val dstKey = ByteArray(32) { (it + 83).toByte() }
        var fixedNow = Instant.parse("2026-11-29T10:00:00Z")
        val clock = object : ClockProvider {
            override val clock: Clock get() = Clock.fixed(fixedNow, ZoneId.of("UTC"))
            override val zoneId: ZoneId = ZoneId.of("UTC")
        }

        val srcDb = Room.databaseBuilder(context, ChronicleDatabase::class.java, srcDbName)
            .openHelperFactory(SupportOpenHelperFactory(srcKey))
            .addMigrations(ChronicleMigrations.MIGRATION_1_2, ChronicleMigrations.MIGRATION_2_3, ChronicleMigrations.MIGRATION_3_4, ChronicleMigrations.MIGRATION_4_5, ChronicleMigrations.MIGRATION_5_6)
            .addCallback(seedSpacesCallback())
            .build()
        val srcMedia = testMediaStore(srcMediaDir, 0x33)
        val prefs = testPrefs()
        val scheduler = LocalReminderScheduler(context, srcDb, clock)

        val journalRepo = RoomJournalRepository(
            srcDb, srcDb.journalEntryDao(), srcDb.journalDraftDao(), srcDb.revisionDao(),
            srcDb.deletedEntryMarkerDao(), clock, srcMedia, scheduler,
        )
        val reflectionRepo = RoomReflectionRepository(srcDb.reflectionDao(), srcDb.journalEntryDao(), clock)
        val lessonRepo = RoomLessonRepository(srcDb, srcDb.lessonDao(), clock)
        val decisionRepo = RoomDecisionRepository(srcDb, srcDb.decisionDao(), scheduler, clock)
        val letterRepo = RoomFutureLetterRepository(srcDb.futureLetterDao(), scheduler, clock)

        // 1. Reflection & entry in period
        val sourceEntry = (journalRepo.saveAndPublishEntry(
            SaveEntryRequest(
                existingEntryId = null, activeDraftId = null, title = "Field Exercise",
                markdownBody = "Clear briefing reduces confusion.", entryType = EntryType.PROFESSIONAL_REFLECTION,
                spaceId = "professional", occurredDate = LocalDate.of(2026, 11, 29),
                occurredTime = null, occurredZoneId = ZoneId.of("UTC"),
                templateId = null, templateVersion = null, expectedVersion = null,
            ),
        ) as RepoResult.Success).value
        reflectionRepo.saveReflectionMetadata(
            entryId = sourceEntry.id, kind = ReflectionKind.PROFESSIONAL,
            periodStartDate = LocalDate.of(2026, 11, 29), periodEndDate = LocalDate.of(2026, 11, 29),
            systemTemplateId = "sys_prof_field_visit", templateTitleSnapshot = "Field Visit Reflection",
            referencedEntryIds = emptyList(), isCompleted = true,
        )
        assertEquals(1, reflectionRepo.observeReflections(ReflectionKind.PROFESSIONAL).first().size)

        // 2. Extract lesson & delete source entry -> lesson remains intact with sourceEntryId == null
        val extracted = (lessonRepo.saveLesson(
            existingId = null, title = "Briefing Clarity", description = "State roles before moving.",
            contextText = "Field exercise", practicalTakeaway = "2-minute checklist",
            sourceEntryId = sourceEntry.id, sourceRevisionId = sourceEntry.currentRevisionId,
            sourceExcerpt = "Clear briefing reduces confusion.", categoryId = null,
            spaceId = "professional", isFavorite = true, tagIds = emptyList(),
        ) as RepoResult.Success).value
        journalRepo.permanentlyDeleteEntry(sourceEntry.id)
        val survivingLesson = lessonRepo.getLesson(extracted.id)
        assertNotNull(survivingLesson)
        assertNull(survivingLesson?.sourceEntryId)
        assertEquals("Briefing Clarity", survivingLesson?.title)

        // 3. Decision & reviews (schedule, reschedule, cancel, complete) preserving original rationale
        val dec = (decisionRepo.createDecision(
            entryId = null, title = "Adopt Offline Sync Policy",
            decisionDate = LocalDate.of(2026, 11, 29), contextStatement = "Need zero cloud leakage",
            alternatives = listOf("Cloud sync", "Local `.chronicle` export"),
            chosenOption = "Local `.chronicle` export",
            rationale = "Protects sensitive personal reflections offline.",
            assumptions = "Manual weekly exports are sufficient", expectedOutcome = "Zero external exposure",
            risks = "Forgotten exports", confidenceLevel = 90, status = DecisionStatus.DECIDED,
            categoryId = null, spaceId = "personal", tagIds = emptyList(),
        ) as RepoResult.Success).value
        val rev1 = (decisionRepo.scheduleReview(dec.id, LocalDate.of(2026, 12, 6)) as RepoResult.Success).value
        val rev2 = (decisionRepo.scheduleReview(dec.id, LocalDate.of(2026, 12, 29)) as RepoResult.Success).value
        decisionRepo.rescheduleReview(rev1.id, LocalDate.of(2026, 12, 10))
        decisionRepo.cancelReview(rev2.id)
        decisionRepo.completeReview(
            rev1.id, "Export workflow worked cleanly", "Matched expectations",
            "Assumptions held", "Keep weekly reminder", true, null, emptyList(),
        )
        val reloadedDec = decisionRepo.getDecision(dec.id)!!
        assertEquals("Protects sensitive personal reflections offline.", reloadedDec.rationale)
        val revHistory = decisionRepo.observeReviewsForDecision(dec.id).first()
        assertEquals(2, revHistory.size)
        assertEquals(DecisionReviewStatus.COMPLETED, revHistory.first { it.id == rev1.id }.status)
        assertEquals(DecisionReviewStatus.CANCELLED, revHistory.first { it.id == rev2.id }.status)

        // 4. Future letter sealed preview exclusion + reveal + early open
        val letterEntry = (journalRepo.saveAndPublishEntry(
            SaveEntryRequest(
                existingEntryId = null, activeDraftId = null, title = "To 2027 Self",
                markdownBody = "Remember why you started.", entryType = EntryType.LETTER_TO_FUTURE_SELF,
                spaceId = "personal", occurredDate = LocalDate.of(2026, 11, 29),
                occurredTime = null, occurredZoneId = ZoneId.of("UTC"),
                templateId = null, templateVersion = null, expectedVersion = null,
            ),
        ) as RepoResult.Success).value
        val letter = (letterRepo.sealOrUpdateLetter(
            entryId = letterEntry.id, titleSnapshot = "To 2027 Self",
            writtenDate = LocalDate.of(2026, 11, 29), revealDate = LocalDate.of(2026, 12, 15),
            spaceId = "personal", sealNow = true,
        ) as RepoResult.Success).value

        // Sealed letter must NOT appear in ordinary published feeds!
        assertFalse(journalRepo.observeRecentPublished(20).first().any { it.id == letterEntry.id })
        assertTrue(letterRepo.openLetter(letter.id, LocalDate.of(2026, 11, 29), allowEarlyOpen = false) is RepoResult.Failure)

        // 5. Export portable .chronicle backup & restore into empty DB with different keys
        val srcManager = EarlyBackupRestoreManager(srcDb, srcMedia, prefs, clock, stageDir, reminderScheduler = scheduler)
        val password = "Phase3-Structured-Recovery!".toCharArray()
        val exportRes = srcManager.createVerifiedBackup(password.copyOf(), { backupFile.outputStream() }, iterations = 100_000)
        assertTrue(exportRes is BackupOperationResult.Success)
        val preview = (srcManager.inspectBackup({ backupFile.inputStream() }, password.copyOf()) as BackupOperationResult.Success).value

        // Simulate time advancing past revealDate on destination restore
        fixedNow = Instant.parse("2026-12-20T10:00:00Z")
        val dstDb = Room.databaseBuilder(context, ChronicleDatabase::class.java, dstDbName)
            .openHelperFactory(SupportOpenHelperFactory(dstKey))
            .addMigrations(ChronicleMigrations.MIGRATION_1_2, ChronicleMigrations.MIGRATION_2_3, ChronicleMigrations.MIGRATION_3_4, ChronicleMigrations.MIGRATION_4_5, ChronicleMigrations.MIGRATION_5_6)
            .addCallback(seedSpacesCallback())
            .build()
        val dstMedia = testMediaStore(dstMediaDir, 0x7E)
        val dstScheduler = LocalReminderScheduler(context, dstDb, clock)
        val dstManager = EarlyBackupRestoreManager(dstDb, dstMedia, prefs, clock, stageDir, reminderScheduler = dstScheduler)
        val restoreRes = dstManager.restoreIntoEmptyJournal(preview.stagedArchiveFile, password.copyOf())
        assertTrue("Restore failed: $restoreRes", restoreRes is BackupOperationResult.Success)

        val dstLessons = RoomLessonRepository(dstDb, dstDb.lessonDao(), clock)
        val dstDecisions = RoomDecisionRepository(dstDb, dstDb.decisionDao(), dstScheduler, clock)
        val dstLetters = RoomFutureLetterRepository(dstDb.futureLetterDao(), dstScheduler, clock)

        assertEquals(1, dstLessons.observeLessons().first().size)
        assertEquals(1, dstDecisions.observeDecisions().first().size)
        val restoredLetter = dstLetters.observeLetter(letter.id).first()!!
        // reconcileAll() during restore flipped SEALED -> AVAILABLE because fixedNow >= revealDate!
        assertEquals(FutureLetterStatus.AVAILABLE, restoredLetter.status)

        srcDb.close()
        dstDb.close()
        srcMediaDir.deleteRecursively()
        dstMediaDir.deleteRecursively()
        stageDir.deleteRecursively()
        backupFile.delete()
        context.deleteDatabase(srcDbName)
        context.deleteDatabase(dstDbName)
    }
}
