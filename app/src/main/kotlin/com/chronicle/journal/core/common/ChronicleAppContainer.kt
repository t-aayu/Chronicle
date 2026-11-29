package com.chronicle.journal.core.common

import android.app.Application
import android.content.Context
import com.chronicle.journal.core.backup.EarlyBackupRestoreManager
import com.chronicle.journal.core.database.ChronicleDatabase
import com.chronicle.journal.core.database.DatabaseInitState
import com.chronicle.journal.core.database.DatabaseInitializer
import com.chronicle.journal.core.location.ForegroundLocationCapturer
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.core.transcription.LocalWhisperTranscriber
import com.chronicle.journal.core.transcription.WhisperModelManager
import com.chronicle.journal.core.work.LocalReminderScheduler
import com.chronicle.journal.data.repository.DataStorePreferencesRepository
import com.chronicle.journal.data.repository.RoomAttachmentRepository
import com.chronicle.journal.data.repository.RoomChapterRepository
import com.chronicle.journal.data.repository.RoomCollectionRepository
import com.chronicle.journal.data.repository.RoomDecisionRepository
import com.chronicle.journal.data.repository.RoomFutureLetterRepository
import com.chronicle.journal.data.repository.RoomJournalRepository
import com.chronicle.journal.data.repository.RoomLessonRepository
import com.chronicle.journal.data.repository.RoomLocationRepository
import com.chronicle.journal.data.repository.RoomOrganizationRepository
import com.chronicle.journal.data.repository.RoomReflectionRepository
import com.chronicle.journal.data.repository.RoomSearchAndAnalyticsRepository
import com.chronicle.journal.data.repository.RoomSpaceRepository
import com.chronicle.journal.data.repository.RoomTemplateRepository
import com.chronicle.journal.domain.repository.AttachmentRepository
import com.chronicle.journal.domain.repository.ChapterRepository
import com.chronicle.journal.domain.repository.CollectionRepository
import com.chronicle.journal.domain.repository.DecisionRepository
import com.chronicle.journal.domain.repository.FutureLetterRepository
import com.chronicle.journal.domain.repository.JournalRepository
import com.chronicle.journal.domain.repository.LessonRepository
import com.chronicle.journal.domain.repository.LocationRepository
import com.chronicle.journal.domain.repository.OrganizationRepository
import com.chronicle.journal.domain.repository.PreferencesRepository
import com.chronicle.journal.domain.repository.ReflectionRepository
import com.chronicle.journal.domain.repository.SearchAndAnalyticsRepository
import com.chronicle.journal.domain.repository.SpaceRepository
import com.chronicle.journal.domain.repository.TemplateRepository
import com.chronicle.journal.worker.TrashExpiryWorker
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface AppDatabaseStatus {
    data object Ready : AppDatabaseStatus
    data class Failed(val error: ChronicleError) : AppDatabaseStatus
}

class ChronicleAppContainer(context: Context) {
    val clockProvider: ClockProvider = SystemClockProvider()
    val preferencesRepository: PreferencesRepository = DataStorePreferencesRepository(context)
    val mediaStore: ManagedMediaStore = ManagedMediaStore.create(context)
    val locationCapturer: ForegroundLocationCapturer = ForegroundLocationCapturer(context.applicationContext, clockProvider)
    val whisperModelManager: WhisperModelManager = WhisperModelManager(context.applicationContext)
    val whisperTranscriber: LocalWhisperTranscriber = LocalWhisperTranscriber(mediaStore, whisperModelManager)

    private val dbInitState: DatabaseInitState = DatabaseInitializer.initialize(context)

    val databaseStatus: AppDatabaseStatus = when (dbInitState) {
        is DatabaseInitState.Ready -> AppDatabaseStatus.Ready
        is DatabaseInitState.Failed -> AppDatabaseStatus.Failed(dbInitState.error)
    }

    val database: ChronicleDatabase? = (dbInitState as? DatabaseInitState.Ready)?.database

    val reminderScheduler: LocalReminderScheduler? = database?.let { db ->
        LocalReminderScheduler(context.applicationContext, db, clockProvider)
    }

    val journalRepository: JournalRepository? = database?.let { db ->
        RoomJournalRepository(
            database = db,
            entryDao = db.journalEntryDao(),
            draftDao = db.journalDraftDao(),
            revisionDao = db.revisionDao(),
            deletedMarkerDao = db.deletedEntryMarkerDao(),
            clockProvider = clockProvider,
            mediaStore = mediaStore,
            reminderScheduler = reminderScheduler,
        )
    }

    val reflectionRepository: ReflectionRepository? = database?.let { db ->
        RoomReflectionRepository(db.reflectionDao(), db.journalEntryDao(), clockProvider)
    }

    val lessonRepository: LessonRepository? = database?.let { db ->
        RoomLessonRepository(db, db.lessonDao(), clockProvider)
    }

    val decisionRepository: DecisionRepository? = database?.let { db ->
        RoomDecisionRepository(db, db.decisionDao(), reminderScheduler, clockProvider)
    }

    val futureLetterRepository: FutureLetterRepository? = database?.let { db ->
        RoomFutureLetterRepository(db.futureLetterDao(), reminderScheduler, clockProvider)
    }

    val attachmentRepository: AttachmentRepository? = database?.let { db ->
        RoomAttachmentRepository(
            database = db,
            attachmentDao = db.attachmentDao(),
            entryAttachmentDao = db.entryAttachmentDao(),
            audioBookmarkDao = db.audioBookmarkDao(),
            mediaStore = mediaStore,
            clockProvider = clockProvider,
        )
    }

    val locationRepository: LocationRepository? = database?.let { db ->
        RoomLocationRepository(db.locationDao())
    }

    val organizationRepository: OrganizationRepository? = database?.let { db ->
        RoomOrganizationRepository(
            database = db,
            tagDao = db.tagDao(),
            categoryDao = db.categoryDao(),
            entryDao = db.journalEntryDao(),
            clockProvider = clockProvider,
        )
    }

    val spaceRepository: SpaceRepository? = database?.let { db ->
        RoomSpaceRepository(db.spaceDao())
    }

    val chapterRepository: ChapterRepository? = database?.let { db ->
        RoomChapterRepository(
            database = db,
            chapterDao = db.chapterDao(),
            attachmentDao = db.attachmentDao(),
            mediaStore = mediaStore,
            clockProvider = clockProvider,
        )
    }

    val collectionRepository: CollectionRepository? = database?.let { db ->
        RoomCollectionRepository(
            collectionDao = db.collectionDao(),
            clockProvider = clockProvider,
        )
    }

    val templateRepository: TemplateRepository? = database?.let { db ->
        RoomTemplateRepository(
            templateDao = db.templateDao(),
            clockProvider = clockProvider,
        )
    }

    val searchAndAnalyticsRepository: SearchAndAnalyticsRepository? = database?.let { db ->
        RoomSearchAndAnalyticsRepository(
            database = db,
            searchAndAnalyticsDao = db.searchAndAnalyticsDao(),
            entryDao = db.journalEntryDao(),
            chapterDao = db.chapterDao(),
            lessonDao = db.lessonDao(),
            decisionDao = db.decisionDao(),
            categoryDao = db.categoryDao(),
            clock = { clockProvider.nowInstant() },
        )
    }

    val earlyBackupRestoreManager: EarlyBackupRestoreManager? = database?.let { db ->
        EarlyBackupRestoreManager(
            database = db,
            mediaStore = mediaStore,
            preferencesRepository = preferencesRepository,
            clockProvider = clockProvider,
            stagingRootDir = File(context.cacheDir, "backup_staging"),
            reminderScheduler = reminderScheduler,
            searchAndAnalyticsRepository = searchAndAnalyticsRepository,
        )
    }
}

class ChronicleApplication : Application() {
    val container: ChronicleAppContainer by lazy { ChronicleAppContainer(this) }
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            container.mediaStore.cleanupStaleStaging()
            container.reminderScheduler?.reconcileAll()
            container.searchAndAnalyticsRepository?.rebuildSearchIndex()
            val prefs = container.preferencesRepository.preferences.first()
            TrashExpiryWorker.syncSchedule(this@ChronicleApplication, prefs.trashRetentionDays)
        }
    }
}
