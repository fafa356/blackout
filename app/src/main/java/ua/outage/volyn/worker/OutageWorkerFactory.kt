package ua.outage.volyn.worker

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import ua.outage.volyn.domain.alerts.AlarmScheduler
import ua.outage.volyn.domain.repository.ScheduleRepository
import ua.outage.volyn.domain.widget.WidgetRefresher

/** Explicit factory: only our worker is created; everything else falls back to default. */
class OutageWorkerFactory(
    private val repository: ScheduleRepository,
    private val alarmScheduler: AlarmScheduler,
    private val widgetRefresher: WidgetRefresher,
) : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? = if (workerClassName == SyncWorker::class.java.name) {
        SyncWorker(appContext, workerParameters, repository, alarmScheduler, widgetRefresher)
    } else null
}
