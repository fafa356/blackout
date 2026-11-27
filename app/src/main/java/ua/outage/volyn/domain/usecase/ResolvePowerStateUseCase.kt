package ua.outage.volyn.domain.usecase

import kotlinx.datetime.LocalDate
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.Freshness
import ua.outage.volyn.domain.model.OutageInterval
import ua.outage.volyn.domain.model.PowerState
import ua.outage.volyn.domain.model.SyncMeta
import ua.outage.volyn.domain.time.ScheduleTime
import java.time.ZonedDateTime

data class PowerResolution(
    val state: PowerState,
    val countdownMinutes: Int?,
    val totalDarkMinutes: Int?,
    val isStale: Boolean,
)

/**
 * Pure, deterministic state engine. No Android, no I/O, no clock of its own.
 *
 * Times are wall-clock minutes inside the Kyiv-local day. `24:00` is 1440,
 * so an interval ending at midnight still "contains" 23:59. At 00:00 the
 * caller supplies the new day's schedule, which is how rollover is handled.
 */
class ResolvePowerStateUseCase(
    private val soonThresholdMinutes: Int = 30,
    private val staleAfterMinutes: Long = 30,
    private val expireAfterMinutes: Long = 48 * 60,
) {
    operator fun invoke(
        now: ZonedDateTime,
        today: DaySchedule?,
        tomorrow: DaySchedule?,
        syncMeta: SyncMeta?,
        emergencyActive: Boolean = false,
    ): PowerResolution {
        val kyivToday = ScheduleTime.kyivDate(now)
        val kyivTomorrow = ScheduleTime.plusDays(kyivToday, 1)
        val todaySchedule = today?.takeIf { it.day == kyivToday }
        val tomorrowSchedule = tomorrow?.takeIf { it.day == kyivTomorrow }
        val minute = ScheduleTime.minuteOfDay(now)

        val freshness = resolveFreshness(syncMeta, now)
        val stale = freshness == Freshness.STALE || freshness == Freshness.EXPIRED

        val allSchedulesPresent = todaySchedule != null || tomorrowSchedule != null
        if (!allSchedulesPresent) {
            return PowerResolution(PowerState.NO_DATA, null, null, stale)
        }

        if (emergencyActive) {
            return PowerResolution(
                PowerState.EMERGENCY,
                null,
                todaySchedule?.totalDark(),
                stale,
            )
        }

        val active = todaySchedule?.intervals?.firstOrNull { it.contains(minute) }
        if (active != null) {
            return PowerResolution(
                PowerState.OUTAGE_ACTIVE,
                (active.endMinuteOfDay - minute).coerceAtLeast(0),
                todaySchedule.totalDark(),
                stale,
            )
        }

        val next = findNext(todaySchedule, tomorrowSchedule, minute, kyivToday, kyivTomorrow)
        val state = if (next != null && next.minutesUntil <= soonThresholdMinutes) {
            PowerState.OUTAGE_SOON
        } else {
            PowerState.POWER_ON
        }

        return PowerResolution(
            state,
            next?.minutesUntil,
            todaySchedule?.totalDark(),
            stale,
        )
    }

    private fun resolveFreshness(meta: SyncMeta?, now: ZonedDateTime): Freshness {
        val last = meta?.lastSuccessfulAt ?: return Freshness.NO_DATA
        val elapsedMinutes =
            (now.toInstant().toEpochMilli() - last.toEpochMilliseconds()) / 60_000L
        return when {
            elapsedMinutes <= staleAfterMinutes -> Freshness.FRESH
            elapsedMinutes <= expireAfterMinutes -> Freshness.STALE
            else -> Freshness.EXPIRED
        }
    }

    private fun DaySchedule.totalDark(): Int = intervals.sumOf { it.durationMinutes }

    private data class NextInterval(
        val interval: OutageInterval,
        val day: LocalDate,
        val minutesUntil: Int,
    )

    private fun findNext(
        today: DaySchedule?,
        tomorrow: DaySchedule?,
        minute: Int,
        todayDate: LocalDate,
        tomorrowDate: LocalDate,
    ): NextInterval? {
        val candidates = mutableListOf<NextInterval>()

        today?.intervals
            ?.filter { it.startMinuteOfDay > minute }
            ?.forEach { candidates += NextInterval(it, todayDate, it.startMinuteOfDay - minute) }

        tomorrow?.intervals?.forEach {
            candidates += NextInterval(
                it,
                tomorrowDate,
                (ScheduleTime.MINUTES_PER_DAY - minute) + it.startMinuteOfDay,
            )
        }

        return candidates.minByOrNull { it.minutesUntil }
    }
}
