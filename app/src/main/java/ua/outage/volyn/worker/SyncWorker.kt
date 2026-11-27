package ua.outage.volyn.worker

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ua.outage.volyn.domain.alerts.AlarmScheduler
import ua.outage.volyn.domain.repository.ScheduleRepository
import ua.outage.volyn.domain.time.SyncSchedule
import ua.outage.volyn.domain.widget.WidgetRefresher
import java.util.concurrent.TimeUnit

class SyncWorker(
    context: Context,
    params: WorkerParameters,
    private val repository: ScheduleRepository,
    private val alarmScheduler: AlarmScheduler,
    private val widgetRefresher: WidgetRefresher,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): androidx.work.ListenableWorker.Result = try {
        val outcome = repository.sync()
        // Recompute the widget countdown from cache even when the fetch failed.
        widgetRefresher.refresh()
        if (outcome.isFailure) {
            retryOrStop()
        } else {
            alarmScheduler.reschedule()
            androidx.work.ListenableWorker.Result.success()
        }
    } catch (e: Exception) {
        runCatching { widgetRefresher.refresh() }
        retryOrStop()
    }

    /** Three attempts total (0, 1, 2), then wait for the next 15-minute period. */
    private fun retryOrStop(): androidx.work.ListenableWorker.Result =
        if (runAttemptCount >= 2) {
            androidx.work.ListenableWorker.Result.failure()
        } else {
            androidx.work.ListenableWorker.Result.retry()
        }

    companion object {
        const val UNIQUE_NAME = "schedule_sync"
    }
}

/** Called once from Application.onCreate(); WorkManager survives process restarts. */
fun schedulePeriodicSync(context: Context) {
    val request = PeriodicWorkRequestBuilder<SyncWorker>(SyncSchedule.BACKGROUND_PERIOD_MINUTES, TimeUnit.MINUTES)
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build(),
        )
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .build()

    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        SyncWorker.UNIQUE_NAME,
        ExistingPeriodicWorkPolicy.UPDATE,
        request,
    )

    // Cold start: populate Room immediately instead of waiting up to 15 minutes.
    val initial = OneTimeWorkRequestBuilder<SyncWorker>()
        .setConstraints(
            Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build(),
        )
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        .build()
    WorkManager.getInstance(context).enqueueUniqueWork(
        "initial_sync",
        ExistingWorkPolicy.REPLACE,
        initial,
    )
}
