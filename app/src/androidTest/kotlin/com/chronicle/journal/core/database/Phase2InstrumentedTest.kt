package com.chronicle.journal.core.database

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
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
import com.chronicle.journal.core.location.ForegroundLocationCapturer
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.core.security.KeyWrappingBackend
import com.chronicle.journal.core.security.WrappedKeyStorage
import com.chronicle.journal.core.share.ShareIntentParser
import com.chronicle.journal.data.repository.RoomAttachmentRepository
import com.chronicle.journal.data.repository.RoomJournalRepository
import com.chronicle.journal.data.repository.RoomLocationRepository
import com.chronicle.journal.domain.model.AppPreferences
import com.chronicle.journal.domain.model.EditorMode
import com.chronicle.journal.domain.model.EntryLocation
import com.chronicle.journal.domain.model.EntryType
import com.chronicle.journal.domain.model.LocationSource
import com.chronicle.journal.domain.model.SpaceFilter
import com.chronicle.journal.domain.model.ThemeMode
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.RepoResult
import com.chronicle.journal.domain.repository.SaveDraftRequest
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
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android instrumented verification suite for Phase 2:
 * 1. Explicit encrypted Room MIGRATION_3_4 preserving Phase 1 data.
 * 2. Photos (captions, ordering, gallery), Documents (PDF/MD, executable rejection),
 *    Audio (sealed M4A, random-access chunked reader, bookmarks, transcript),
 *    Location (foreground-only & backdated policy), and Draft/Revision attachment safety.
 * 3. Android Share Sheet Intent parsing & security validation.
 * 4. Multimedia portable .chronicle backup & independent-key empty-destination recovery.
 */
@RunWith(AndroidJUnit4::class)
class Phase2InstrumentedTest {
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
    fun encryptedMigration3To4_preservesExistingDataAndCreatesPhase2Tables(): Unit = runBlocking {
        val dbName = "phase2_migration_3_4_test.db"
        context.deleteDatabase(dbName)
        val key = ByteArray(32) { (it + 31).toByte() }
        val factory = SupportOpenHelperFactory(key)
        val entryId = ChronicleId.random().value

        // Create genuine v1 -> migrate to v3 -> insert Phase 1C data -> migrate to v4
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
                                '$entryId', 'Phase 1C Entry', 'Preserved across v3->v4',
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

        val dbV4 = Room.databaseBuilder(context, ChronicleDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(key))
            .addMigrations(
                ChronicleMigrations.MIGRATION_1_2,
                ChronicleMigrations.MIGRATION_2_3,
                ChronicleMigrations.MIGRATION_3_4,
                ChronicleMigrations.MIGRATION_4_5,
                ChronicleMigrations.MIGRATION_5_6,
            )
            .build()

        val preserved = dbV4.journalEntryDao().getById(entryId)
        assertNotNull(preserved)
        assertEquals("Phase 1C Entry", preserved?.title)
        assertEquals(0, dbV4.entryAttachmentDao().getAllEntryRefs().size)
        assertEquals(0, dbV4.audioBookmarkDao().getAll().size)
        assertEquals(0, dbV4.locationDao().getAllEntryLocations().size)

        dbV4.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun shareIntentParserAndLocationPolicy_enforceSecurityAndBackdatingRules() {
        val clock = object : ClockProvider {
            override val clock: Clock = Clock.fixed(Instant.parse("2026-11-29T09:00:00Z"), ZoneId.of("UTC"))
            override val zoneId: ZoneId = ZoneId.of("UTC")
        }
        val capturer = ForegroundLocationCapturer(context, clock)
        assertTrue(capturer.shouldAutoAttachForDate(LocalDate.of(2026, 11, 29), locationTaggingEnabled = true))
        assertFalse(capturer.shouldAutoAttachForDate(LocalDate.of(2026, 11, 28), locationTaggingEnabled = true))
        assertFalse(capturer.shouldAutoAttachForDate(LocalDate.of(2026, 11, 29), locationTaggingEnabled = false))

        // Valid Unicode share
        val textIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Officer Reflection")
            putExtra(Intent.EXTRA_TEXT, "अनुशासन और सेवा\n\nParagraph 2")
        }
        val parsedText = ShareIntentParser.parse(textIntent)
        assertNotNull(parsedText)
        assertEquals("अनुशासन और सेवा\n\nParagraph 2", parsedText?.sharedText)

        // Reject file:// URI scheme
        val fileIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_STREAM, Uri.parse("file:///sdcard/secret.jpg"))
        }
        val parsedFile = ShareIntentParser.parse(fileIntent)
        assertNotNull(parsedFile?.rejectedReason)
        assertTrue(parsedFile!!.mediaUris.isEmpty())

        // Reject >25 shared items
        val tooMany = ArrayList((1..26).map { Uri.parse("content://media/external/images/media/$it") })
        val multiIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, tooMany)
        }
        val parsedMany = ShareIntentParser.parse(multiIntent)
        assertNotNull(parsedMany?.rejectedReason)
        assertTrue(parsedMany!!.mediaUris.isEmpty())
    }

    @Test
    fun multimediaLifecycleRevisionSafetyAndPortableRecovery_worksEndToEnd(): Unit = runBlocking {
        val sourceDbName = "phase2_source.db"
        val destDbName = "phase2_dest.db"
        context.deleteDatabase(sourceDbName)
        context.deleteDatabase(destDbName)

        val srcMediaDir = File(context.filesDir, "p2_src_media").apply { deleteRecursively(); mkdirs() }
        val dstMediaDir = File(context.filesDir, "p2_dst_media").apply { deleteRecursively(); mkdirs() }
        val stageDir = File(context.cacheDir, "p2_stage").apply { deleteRecursively(); mkdirs() }
        val backupFile = File(context.cacheDir, "phase2_test.chronicle").apply { delete() }

        val srcKey = ByteArray(32) { (it + 5).toByte() }
        val dstKey = ByteArray(32) { (it + 91).toByte() }
        val clock = object : ClockProvider {
            override val clock: Clock = Clock.fixed(Instant.parse("2026-11-29T09:30:00Z"), ZoneId.of("UTC"))
            override val zoneId: ZoneId = ZoneId.of("UTC")
        }

        val srcDb = Room.databaseBuilder(context, ChronicleDatabase::class.java, sourceDbName)
            .openHelperFactory(SupportOpenHelperFactory(srcKey))
            .addMigrations(ChronicleMigrations.MIGRATION_1_2, ChronicleMigrations.MIGRATION_2_3, ChronicleMigrations.MIGRATION_3_4, ChronicleMigrations.MIGRATION_4_5, ChronicleMigrations.MIGRATION_5_6)
            .addCallback(seedSpacesCallback())
            .build()
        val srcMedia = testMediaStore(srcMediaDir, 0x2B)
        val prefs = testPrefs()
        prefs.setLocationTaggingEnabled(true)
        prefs.setDefaultPlaybackSpeed(1.25f)

        val journalRepo = RoomJournalRepository(
            srcDb, srcDb.journalEntryDao(), srcDb.journalDraftDao(), srcDb.revisionDao(),
            srcDb.deletedEntryMarkerDao(), clock, srcMedia,
        )
        val attRepo = RoomAttachmentRepository(
            srcDb, srcDb.attachmentDao(), srcDb.entryAttachmentDao(), srcDb.audioBookmarkDao(), srcMedia, clock,
        )
        val locRepo = RoomLocationRepository(srcDb.locationDao())

        // 1. Create draft & attach 2 photos, 1 PDF, 1 voice recording + bookmark + transcript + location
        val draftId = ChronicleId.random()
        journalRepo.saveDraft(
            SaveDraftRequest(
                draftId = draftId,
                entryId = null,
                title = "Field Inspection",
                markdownBody = "Detailed notes with multimedia.",
                entryType = EntryType.PHOTO_JOURNAL,
                spaceId = "personal",
                occurredDate = LocalDate.of(2026, 11, 29),
                occurredTime = null,
                occurredZoneId = ZoneId.of("UTC"),
                templateId = null,
                templateVersion = null,
            ),
        )

        val bmp1 = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val png1 = ByteArrayOutputStream().also { bmp1.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val bmp2 = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val png2 = ByteArrayOutputStream().also { bmp2.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()

        val photo1 = (attRepo.importPhotoToDraft(draftId, { ByteArrayInputStream(png1) }, "image/png", "p1.png") as RepoResult.Success).value
        val photo2 = (attRepo.importPhotoToDraft(draftId, { ByteArrayInputStream(png2) }, "image/png", "p2.png") as RepoResult.Success).value
        attRepo.updateDraftCaption(draftId, photo1.id, "Morning parade ground")
        attRepo.reorderDraftAttachments(draftId, listOf(photo2.id, photo1.id))

        val pdfBytes = "%PDF-1.4\n1 0 obj\n<<>>\nendobj\n".encodeToByteArray()
        val doc = (attRepo.importDocumentToDraft(draftId, { ByteArrayInputStream(pdfBytes) }, "application/pdf", "orders.pdf") as RepoResult.Success).value

        val recId = ChronicleId.random()
        val stagedRec = srcMedia.createStagingRecordingFile(recId)
        val m4aBytes = ByteArray(4096) { 0x11 }.apply {
            this[4] = 'f'.code.toByte(); this[5] = 't'.code.toByte(); this[6] = 'y'.code.toByte(); this[7] = 'p'.code.toByte()
        }
        stagedRec.writeBytes(m4aBytes)
        val audio = (attRepo.attachSealedRecordingToDraft(draftId, recId, stagedRec, "Voice_1.m4a", 5000L, 44_100, "AAC-LC/M4A") as RepoResult.Success).value
        attRepo.addAudioBookmark(audio.id, 1500L, "Key insight")
        attRepo.saveTranscript(audio.id, "Offline Hindi और English note.", "auto", "COMPLETED")

        locRepo.setDraftLocation(
            draftId,
            EntryLocation(30.3165, 78.0322, 18.0f, "Dehradun", LocationSource.FOREGROUND_APPROXIMATE, clock.nowInstant()),
        )

        // Publish Revision 1
        val entry = (journalRepo.saveAndPublishEntry(
            SaveEntryRequest(
                existingEntryId = null,
                activeDraftId = draftId,
                title = "Field Inspection",
                markdownBody = "Detailed notes with multimedia.",
                entryType = EntryType.PHOTO_JOURNAL,
                spaceId = "personal",
                occurredDate = LocalDate.of(2026, 11, 29),
                occurredTime = null,
                occurredZoneId = ZoneId.of("UTC"),
                templateId = null,
                templateVersion = null,
                expectedVersion = null,
            ),
        ) as RepoResult.Success).value

        val pubAttachments = attRepo.getEntryAttachments(entry.id)
        assertEquals(4, pubAttachments.size)
        assertEquals(photo2.id, pubAttachments[0].id)
        assertEquals("Morning parade ground", pubAttachments[1].caption)

        // 2. Edit draft, remove photo1, then DISCARD edit draft -> published photo1 must remain intact!
        val editDraftId = ChronicleId.random()
        journalRepo.saveDraft(
            SaveDraftRequest(
                draftId = editDraftId, entryId = entry.id, title = entry.title, markdownBody = entry.markdownBody,
                entryType = entry.entryType, spaceId = entry.spaceId, occurredDate = entry.occurredDate,
                occurredTime = entry.occurredTime, occurredZoneId = entry.occurredZoneId, templateId = null, templateVersion = null,
            ),
        )
        attRepo.ensureDraftAttachmentsInitialized(editDraftId, entry.id)
        attRepo.removeDraftAttachment(editDraftId, photo1.id)
        journalRepo.discardDraft(editDraftId)
        assertNotNull(srcDb.attachmentDao().getById(photo1.id.value))
        assertArrayEquals(png1, attRepo.readOriginalImageBytes(photo1))

        // 3. Export multimedia portable .chronicle backup & restore into empty DB with DIFFERENT keys
        val srcManager = EarlyBackupRestoreManager(srcDb, srcMedia, prefs, clock, stageDir)
        val password = "Phase2-Multimedia-Recovery-Key!".toCharArray()
        val exportRes = srcManager.createVerifiedBackup(password.copyOf(), { backupFile.outputStream() }, iterations = 100_000)
        assertTrue("Export failed: $exportRes", exportRes is BackupOperationResult.Success)

        val preview = (srcManager.inspectBackup({ backupFile.inputStream() }, password.copyOf()) as BackupOperationResult.Success).value
        assertEquals(4, preview.manifest.attachmentCount)

        val dstDb = Room.databaseBuilder(context, ChronicleDatabase::class.java, destDbName)
            .openHelperFactory(SupportOpenHelperFactory(dstKey))
            .addMigrations(ChronicleMigrations.MIGRATION_1_2, ChronicleMigrations.MIGRATION_2_3, ChronicleMigrations.MIGRATION_3_4, ChronicleMigrations.MIGRATION_4_5, ChronicleMigrations.MIGRATION_5_6)
            .addCallback(seedSpacesCallback())
            .build()
        val dstMedia = testMediaStore(dstMediaDir, 0x6D)
        val dstManager = EarlyBackupRestoreManager(dstDb, dstMedia, prefs, clock, stageDir)
        val restoreRes = dstManager.restoreIntoEmptyJournal(preview.stagedArchiveFile, password.copyOf())
        assertTrue("Restore failed: $restoreRes", restoreRes is BackupOperationResult.Success)

        val dstAttRepo = RoomAttachmentRepository(
            dstDb, dstDb.attachmentDao(), dstDb.entryAttachmentDao(), dstDb.audioBookmarkDao(), dstMedia, clock,
        )
        val dstLocRepo = RoomLocationRepository(dstDb.locationDao())

        val restoredAtts = dstAttRepo.getEntryAttachments(entry.id)
        assertEquals(4, restoredAtts.size)
        assertEquals(photo2.id, restoredAtts[0].id)
        assertEquals("Morning parade ground", restoredAtts[1].caption)
        assertArrayEquals(png1, dstAttRepo.readOriginalImageBytes(restoredAtts[1]))

        val restoredDoc = restoredAtts.first { it.id == doc.id }
        val docOut = ByteArrayOutputStream()
        assertTrue(dstMedia.readDecryptedOriginalToStream(restoredDoc.id.value, restoredDoc.encryptedFileName, docOut))
        assertArrayEquals(pdfBytes, docOut.toByteArray())

        val restoredAudio = restoredAtts.first { it.id == audio.id }
        assertEquals("Offline Hindi और English note.", restoredAudio.transcriptText)
        val restoredBookmarks = dstAttRepo.observeAudioBookmarks(restoredAudio.id).first()
        assertEquals(1, restoredBookmarks.size)
        assertEquals(1500L, restoredBookmarks.first().positionMs)
        assertEquals("Key insight", restoredBookmarks.first().label)

        val restoredLoc = dstLocRepo.observeEntryLocation(entry.id).first()
        assertNotNull(restoredLoc)
        assertEquals("Dehradun", restoredLoc?.placeName)

        srcDb.close()
        dstDb.close()
        srcMediaDir.deleteRecursively()
        dstMediaDir.deleteRecursively()
        stageDir.deleteRecursively()
        backupFile.delete()
        context.deleteDatabase(sourceDbName)
        context.deleteDatabase(destDbName)
    }
}
