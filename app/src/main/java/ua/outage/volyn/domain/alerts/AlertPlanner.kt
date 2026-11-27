package ua.outage.volyn.domain.alerts

import kotlinx.datetime.LocalDate
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.time.ScheduleTime
import java.time.ZonedDateTime

enum class AlertType { PRE_OUTAGE, POWER_BACK }

data class AlertRequest(
    val requestId: Int,
    val type: AlertType,
    val queueId: String,
    val intervalStartMinute: Int,
    val triggerAtMillis: Long,
    val title: String,
    val message: String,
)

/**
 * Pure trigger-time calculation from cached schedules — works offline.
 * All times are resolved through Europe/Kyiv at planning time (DST-safe).
 */
class AlertPlanner {

    fun plan(
        queue: Queue,
        today: DaySchedule?,
        tomorrow: DaySchedule?,
        now: ZonedDateTime,
        leadMinutes: Int,
        enabled: Boolean,
    ): List<AlertRequest> {
        if (!enabled) return emptyList()

        val nowMillis = now.toInstant().toEpochMilli()
        val todayDate = ScheduleTime.kyivDate(now)
        val tomorrowDate = ScheduleTime.plusDays(todayDate, 1)
        val requests = mutableListOf<AlertRequest>()

        listOf(today to todayDate, tomorrow to tomorrowDate).forEach { (schedule, day) ->
            schedule?.intervals?.forEach { interval ->
                val startMillis = epochMillis(day, interval.startMinuteOfDay)
                val endMillis = epochMillis(day, interval.endMinuteOfDay)
                val preTrigger = startMillis - leadMinutes * 60_000L

                if (preTrigger > nowMillis) {
                    requests += AlertRequest(
                        requestId = requestId(queue.id, day, interval.startMinuteOfDay, AlertType.PRE_OUTAGE),
                        type = AlertType.PRE_OUTAGE,
                        queueId = queue.id,
                        intervalStartMinute = interval.startMinuteOfDay,
                        triggerAtMillis = preTrigger,
                        title = "Відключення через $leadMinutes хв",
                        message = "${queue.header} · з " +
                            "${ScheduleTime.formatMinute(interval.startMinuteOfDay)} " +
                            "до ${ScheduleTime.formatMinute(interval.endMinuteOfDay)}",
                    )
                }
                if (endMillis > nowMillis) {
                    requests += AlertRequest(
                        requestId = requestId(queue.id, day, interval.startMinuteOfDay, AlertType.POWER_BACK),
                        type = AlertType.POWER_BACK,
                        queueId = queue.id,
                        intervalStartMinute = interval.startMinuteOfDay,
                        triggerAtMillis = endMillis,
                        title = "Світло має повернутися",
                        message = "${queue.header} · за графіком о " +
                            ScheduleTime.formatMinute(interval.endMinuteOfDay),
                    )
                }
            }
        }

        return requests.sortedBy { it.triggerAtMillis }
    }

    private fun epochMillis(day: LocalDate, minuteOfDay: Int): Long {
        val javaDay = java.time.LocalDate.parse(day.toString())
        val zoned = if (minuteOfDay >= ScheduleTime.MINUTES_PER_DAY) {
            javaDay.plusDays(1).atTime(0, 0)
        } else {
            javaDay.atTime(minuteOfDay / 60, minuteOfDay % 60)
        }
        return zoned.atZone(ScheduleTime.KYIV_ZONE_ID).toInstant().toEpochMilli()
    }

    /** Deterministic id: the same event always replaces its previous alarm. */
    private fun requestId(
        queueId: String,
        day: LocalDate,
        startMinute: Int,
        type: AlertType,
    ): Int {
        var hash = queueId.hashCode() xor day.toEpochDays().toInt() xor (startMinute shl 4) xor type.ordinal
        hash = hash xor (hash ushr 16)
        return hash and 0x7FFFFFFF
    }
}
