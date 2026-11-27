package ua.outage.volyn.worker

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.first
import ua.outage.volyn.domain.alerts.AlertRequest
import ua.outage.volyn.domain.alerts.AlarmScheduler
import ua.outage.volyn.domain.alerts.AlertPlanner
import ua.outage.volyn.domain.repository.Clock
import ua.outage.volyn.domain.repository.ScheduleRepository
import ua.outage.volyn.domain.repository.SettingsRepository
import ua.outage.volyn.domain.time.ScheduleTime
import ua.outage.volyn.worker.NotificationContract.EXTRA_MESSAGE
import ua.outage.volyn.worker.NotificationContract.EXTRA_NOTIFICATION_ID
import ua.outage.volyn.worker.NotificationContract.EXTRA_QUEUE_ID
import ua.outage.volyn.worker.NotificationContract.EXTRA_START_MIN
import ua.outage.volyn.worker.NotificationContract.EXTRA_TITLE

class AndroidAlarmScheduler(
    private val context: Context,
    private val settings: SettingsRepository,
    private val repository: ScheduleRepository,
    private val clock: Clock,
    private val planner: AlertPlanner,
) : AlarmScheduler {

    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override suspend fun reschedule() {
        if (alarmManager == null) return

        settings.scheduledAlarmIds().forEach { storedId ->
            storedId.toIntOrNull()?.let { alarmManager.cancel(pendingIntent(it)) }
        }

        if (!settings.notificationsEnabled()) {
            settings.setScheduledAlarmIds(emptySet())
            return
        }

        val queueId = settings.selectedQueueId() ?: run {
            settings.setScheduledAlarmIds(emptySet())
            return
        }
        val queue = repository.observeQueue(queueId).first() ?: run {
            settings.setScheduledAlarmIds(emptySet())
            return
        }

        val now = clock.kyivNow()
        val today = repository.observeDay(queueId, ScheduleTime.kyivDate(now)).first()
        val tomorrow = repository.observeDay(
            queueId,
            ScheduleTime.plusDays(ScheduleTime.kyivDate(now), 1),
        ).first()

        val requests = planner.plan(
            queue = queue,
            today = today,
            tomorrow = tomorrow,
            now = now,
            leadMinutes = settings.notifyOffsetMinutes(),
            enabled = true,
        )

        requests.forEach { request ->
            val intent = pendingIntent(request.requestId, request)
            if (canScheduleExact()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, request.triggerAtMillis, intent)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, request.triggerAtMillis, intent)
            }
        }
        settings.setScheduledAlarmIds(requests.map { it.requestId.toString() }.toSet())
    }

    private fun canScheduleExact(): Boolean {
        if (alarmManager == null) return false
        return if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) true
        else alarmManager.canScheduleExactAlarms()
    }

    private fun pendingIntent(requestId: Int, request: AlertRequest? = null): PendingIntent {
        val intent = Intent(context, OutageAlarmReceiver::class.java).apply {
            if (request != null) {
                putExtra(EXTRA_TITLE, request.title)
                putExtra(EXTRA_MESSAGE, request.message)
                putExtra(EXTRA_QUEUE_ID, request.queueId)
                putExtra(EXTRA_START_MIN, request.intervalStartMinute)
                putExtra(EXTRA_NOTIFICATION_ID, request.requestId)
            }
        }
        return PendingIntent.getBroadcast(
            context,
            requestId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
