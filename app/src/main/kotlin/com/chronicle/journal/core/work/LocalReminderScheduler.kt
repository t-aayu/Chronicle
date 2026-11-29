package com.chronicle.journal.core.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.chronicle.journal.MainActivity
import com.chronicle.journal.R
import com.chronicle.journal.core.common.ChronicleApplication
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.common.ClockProvider
import com.chronicle.journal.core.database.ChronicleDatabase
import com.chronicle.journal.core.database.LocalReminderEntity
import com.chronicle.journal.domain.model.EntryStatus
import com.chronicle.journal.domain.model.FutureLetterStatus
import com.chronicle.journal.domain.model.ReminderKind
import java.time.Duration
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Reusable local WorkManager scheduler for Phase 3 decision reviews and future letters.
 * Never embeds sensitive journal, decision, or letter text in WorkManager inputData or notifications.
 */
class LocalReminderScheduler(
    private val context: Context,
    private val database: ChronicleDatabase,
    private val clockProvider: ClockProvider,
) {
    private val appContext = context.applicationContext

    suspend fun scheduleOrUpdate(
        kind: ReminderKind,
        targetId: ChronicleId,
        triggerDate: LocalDate,
    ) {
        val now = clockProvider.nowInstant().toEpochMilli()
        val existing = database.reminderDao().getByTargetId(targetId.value)
        val reminderId = existing?.id ?: ChronicleId.random().value
        val workName = existing?.workName ?: "chronicle_reminder_${targetId.value}"

        database.reminderDao().upsert(
            LocalReminderEntity(
                id = reminderId,
                kind = kind.name,
                targetId = targetId.value,
                triggerDate = triggerDate.toString(),
                status = STATUS_PENDING,
                workName = workName,
                createdAtUtc = existing?.createdAtUtc ?: now,
                updatedAtUtc = now,
            ),
        )
        enqueueWork(reminderId, kind, targetId.value, triggerDate, workName)
    }

    suspend fun cancelForTarget(targetId: ChronicleId) {
        val existing = database.reminderDao().getByTargetId(targetId.value)
        val workName = existing?.workName ?: "chronicle_reminder_${targetId.value}"
        runCatching { WorkManager.getInstance(appContext).cancelUniqueWork(workName) }
        database.reminderDao().updateStatusByTarget(
            targetId = targetId.value,
            status = STATUS_CANCELLED,
            updatedAtUtc = clockProvider.nowInstant().toEpochMilli(),
        )
    }

    suspend fun reconcileAll() {
        val today = clockProvider.todayLocalDate()
        val dueLetters = database.futureLetterDao().getSealedLettersDueBy(today.toString())
        val now = clockProvider.nowInstant().toEpochMilli()
        for (letter in dueLetters) {
            database.futureLetterDao().upsert(
                letter.copy(status = FutureLetterStatus.AVAILABLE.name, updatedAtUtc = now),
            )
        }

        val pending = database.reminderDao().getAllPending()
        for (rem in pending) {
            val kind = ReminderKind.fromRaw(rem.kind)
            val valid = when (kind) {
                ReminderKind.DECISION_REVIEW -> {
                    val rev = database.decisionDao().getReviewById(rem.targetId)
                    val dec = rev?.let { database.decisionDao().getById(it.decisionId) }
                    val entry = dec?.entryId?.let { database.journalEntryDao().getById(it) }
                    rev != null && rev.status == "SCHEDULED" && (entry == null || entry.status != EntryStatus.TRASHED.name)
                }
                ReminderKind.FUTURE_LETTER -> {
                    val letter = database.futureLetterDao().getById(rem.targetId)
                    val entry = letter?.let { database.journalEntryDao().getById(it.entryId) }
                    letter != null &&
                        (letter.status == FutureLetterStatus.SEALED.name || letter.status == FutureLetterStatus.AVAILABLE.name) &&
                        (entry == null || entry.status != EntryStatus.TRASHED.name)
                }
            }

            if (!valid) {
                runCatching { WorkManager.getInstance(appContext).cancelUniqueWork(rem.workName) }
                database.reminderDao().updateStatusByTarget(rem.targetId, STATUS_CANCELLED, now)
            } else {
                val trigger = LocalDate.parse(rem.triggerDate)
                enqueueWork(rem.id, kind, rem.targetId, trigger, rem.workName)
            }
        }
    }

    private fun enqueueWork(
        reminderId: String,
        kind: ReminderKind,
        targetId: String,
        triggerDate: LocalDate,
        workName: String,
    ) {
        val nowInstant = clockProvider.nowInstant()
        val targetInstant = triggerDate.atTime(9, 0).atZone(clockProvider.zoneId).toInstant()
        val delayMs = Duration.between(nowInstant, targetInstant).toMillis().coerceAtLeast(0L)

        val request = OneTimeWorkRequestBuilder<ChronicleReminderWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(
                workDataOf(
                    KEY_REMINDER_ID to reminderId,
                    KEY_KIND to kind.name,
                    KEY_TARGET_ID to targetId,
                ),
            )
            .build()

        runCatching {
            WorkManager.getInstance(appContext).enqueueUniqueWork(
                workName,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }

    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_FIRED = "FIRED"
        const val STATUS_CANCELLED = "CANCELLED"
        const val KEY_REMINDER_ID = "reminder_id"
        const val KEY_KIND = "reminder_kind"
        const val KEY_TARGET_ID = "target_id"
        const val CHANNEL_ID = "chronicle_reminders"
    }
}

class ChronicleReminderWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? ChronicleApplication ?: return Result.success()
        val db = app.container.database ?: return Result.success()
        val kindRaw = inputData.getString(LocalReminderScheduler.KEY_KIND) ?: return Result.success()
        val targetId = inputData.getString(LocalReminderScheduler.KEY_TARGET_ID) ?: return Result.success()
        val kind = ReminderKind.fromRaw(kindRaw)
        val now = app.container.clockProvider.nowInstant().toEpochMilli()

        val shouldNotify = when (kind) {
            ReminderKind.DECISION_REVIEW -> {
                val rev = db.decisionDao().getReviewById(targetId)
                val dec = rev?.let { db.decisionDao().getById(it.decisionId) }
                val entry = dec?.entryId?.let { db.journalEntryDao().getById(it) }
                rev != null && rev.status == "SCHEDULED" && (entry == null || entry.status != EntryStatus.TRASHED.name)
            }
            ReminderKind.FUTURE_LETTER -> {
                val letter = db.futureLetterDao().getById(targetId)
                val entry = letter?.let { db.journalEntryDao().getById(it.entryId) }
                val valid = letter != null &&
                    (letter.status == FutureLetterStatus.SEALED.name || letter.status == FutureLetterStatus.AVAILABLE.name) &&
                    (entry == null || entry.status != EntryStatus.TRASHED.name)
                if (valid && letter!!.status == FutureLetterStatus.SEALED.name) {
                    db.futureLetterDao().upsert(letter.copy(status = FutureLetterStatus.AVAILABLE.name, updatedAtUtc = now))
                }
                valid
            }
        }

        if (!shouldNotify) {
            db.reminderDao().updateStatusByTarget(targetId, LocalReminderScheduler.STATUS_CANCELLED, now)
            return Result.success()
        }

        postPrivacySafeNotification(kind, targetId.hashCode())
        db.reminderDao().updateStatusByTarget(targetId, LocalReminderScheduler.STATUS_FIRED, now)
        return Result.success()
    }

    private fun postPrivacySafeNotification(kind: ReminderKind, notificationId: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                applicationContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            LocalReminderScheduler.CHANNEL_ID,
            "Chronicle Reminders",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Privacy-safe local reminders for decision reviews and future letters."
        }
        manager.createNotificationChannel(channel)

        val message = when (kind) {
            ReminderKind.DECISION_REVIEW -> "A Chronicle decision review is due."
            ReminderKind.FUTURE_LETTER -> "A letter from your past is ready to open."
        }

        val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            applicationContext,
            notificationId,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(applicationContext, LocalReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Chronicle")
            .setContentText(message)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()

        runCatching { NotificationManagerCompat.from(applicationContext).notify(notificationId, notification) }
    }
}
