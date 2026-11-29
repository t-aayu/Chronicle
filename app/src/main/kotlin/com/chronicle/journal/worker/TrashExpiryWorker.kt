package com.chronicle.journal.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.chronicle.journal.core.common.ChronicleApplication
import com.chronicle.journal.domain.repository.RepoResult
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first

/**
 * Best-effort WorkManager job that purges trashed entries past the configured retention period.
 * Revalidates eligibility inside a repository transaction before permanent deletion.
 */
class TrashExpiryWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as? ChronicleApplication)?.container ?: return Result.success()
        val journalRepo = container.journalRepository ?: return Result.success()
        val retentionDays = container.preferencesRepository.preferences.first().trashRetentionDays
            ?: return Result.success()

        return when (journalRepo.purgeExpiredTrash(retentionDays)) {
            is RepoResult.Success -> Result.success()
            is RepoResult.Failure -> Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "chronicle_trash_expiry_cleanup"

        fun syncSchedule(context: Context, retentionDays: Int?) {
            val workManager = WorkManager.getInstance(context.applicationContext)
            if (retentionDays == null) {
                workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
            } else {
                val request = PeriodicWorkRequestBuilder<TrashExpiryWorker>(24, TimeUnit.HOURS).build()
                workManager.enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request,
                )
            }
        }
    }
}
