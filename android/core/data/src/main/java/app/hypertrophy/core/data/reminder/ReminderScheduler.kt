package app.hypertrophy.core.data.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequest
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.hypertrophy.core.data.local.ReminderSettingsEntity
import app.hypertrophy.core.data.local.ScheduledWorkoutEntity
import app.hypertrophy.core.data.local.TrainingDao
import app.hypertrophy.core.data.network.AuthSessionStore
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Rechecks the local plan after reboot and periodically without any network call. */
@HiltWorker
class ReminderReconcileWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val trainingDao: TrainingDao,
    private val scheduler: ReminderScheduler,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val userId = AuthSessionStore.userId?.takeIf { it.isNotBlank() }
            ?: return Result.success()
        return runCatching {
            scheduler.schedule(
                userId = userId,
                settings = trainingDao.observeReminderSettings(userId).first(),
                schedule = trainingDao.observeSchedule(userId).first(),
            )
        }.fold(onSuccess = { Result.success() }, onFailure = { Result.retry() })
    }
}

/** Reconciles Room schedule state into exact local alarms. */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val trainingDao: TrainingDao,
) {
    suspend fun reconcileNow(userId: String) {
        schedule(
            userId = userId,
            settings = trainingDao.observeReminderSettings(userId).first(),
            schedule = trainingDao.observeSchedule(userId).first(),
        )
    }

    suspend fun schedule(
        userId: String,
        settings: ReminderSettingsEntity?,
        schedule: List<ScheduledWorkoutEntity>,
    ) {
        // Only alarms owned by this user are recomputed.
        ReminderNotification.ensureChannel(context)
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val userKey = "user:$userId"
        val previousKeys = prefs.getStringSet(userKey, emptySet()).orEmpty().toSet()
        previousKeys.forEach { key -> cancel(alarmManager, key) }

        val alarms = ReminderSchedule.plan(schedule, settings, System.currentTimeMillis())
        alarms.forEach { alarm -> set(alarmManager, alarm) }
        prefs.edit()
            .putStringSet(userKey, alarms.map { it.key }.toSet())
            .apply()
    }

    fun scheduleReconcile() {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            RECONCILE_PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            reconcilePeriodicRequest(),
        )
        WorkManager.getInstance(context).enqueueUniqueWork(
            RECONCILE_NOW_WORK,
            ExistingWorkPolicy.REPLACE,
            reconcileRequest(),
        )
    }

    private fun pendingIntent(alarm: ReminderAlarm): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra(ReminderNotification.EXTRA_KEY, alarm.key)
            .putExtra(ReminderNotification.EXTRA_TITLE, alarm.title)
            .putExtra(ReminderNotification.EXTRA_EPOCH_DAY, alarm.epochDay)
        return PendingIntent.getBroadcast(
            context,
            alarm.key.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun cancel(alarmManager: AlarmManager, key: String) {
        val placeholder = ReminderAlarm(key, "", 0L, "", 0L)
        alarmManager.cancel(pendingIntent(placeholder))
    }

    private fun set(alarmManager: AlarmManager, alarm: ReminderAlarm) {
        val pendingIntent = pendingIntent(alarm)
        val canScheduleExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            alarmManager.canScheduleExactAlarms()
        if (canScheduleExact) {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                alarm.triggerAtMillis,
                pendingIntent,
            )
        } else {
            // Graceful fallback when the user has not granted exact-alarm access.
            alarmManager.setWindow(
                AlarmManager.RTC_WAKEUP,
                alarm.triggerAtMillis,
                WINDOW_MILLIS,
                pendingIntent,
            )
        }
    }

    companion object {
        private const val PREFS = "reminder_alarms"
        private const val RECONCILE_PERIODIC_WORK = "hypertrophy-reminder-reconcile"
        private const val RECONCILE_NOW_WORK = "hypertrophy-reminder-reconcile-now"
        private const val WINDOW_MILLIS = 60_000L

        fun reconcileRequest(): OneTimeWorkRequest = OneTimeWorkRequestBuilder<ReminderReconcileWorker>()
            .setConstraints(Constraints.Builder().build())
            .build()

        fun reconcilePeriodicRequest(): PeriodicWorkRequest =
            PeriodicWorkRequestBuilder<ReminderReconcileWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().build())
                .build()
    }
}
