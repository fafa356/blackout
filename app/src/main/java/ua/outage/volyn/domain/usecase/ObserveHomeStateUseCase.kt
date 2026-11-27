package ua.outage.volyn.domain.usecase

import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.domain.model.HomeUiState
import ua.outage.volyn.domain.model.PowerState
import ua.outage.volyn.domain.model.ScheduleSource
import ua.outage.volyn.domain.model.SourceStatus
import ua.outage.volyn.domain.model.SyncMeta
import ua.outage.volyn.domain.repository.ScheduleRepository
import ua.outage.volyn.domain.repository.SettingsRepository
import ua.outage.volyn.domain.time.ScheduleTime
import java.time.ZonedDateTime

class ObserveHomeStateUseCase(
    private val settings: SettingsRepository,
    private val repository: ScheduleRepository,
    private val resolve: ResolvePowerStateUseCase,
    private val format: FormatScheduleTextUseCase,
    private val tickFlow: Flow<ZonedDateTime>,
) {
    operator fun invoke(): Flow<HomeUiState> {
        val queueFlow: Flow<ua.outage.volyn.domain.model.Queue?> =
            settings.observeSelectedQueueId().flatMapLatest { id ->
                if (id == null) flowOf(null) else repository.observeQueue(id)
            }

        return combine(
            queueFlow,
            settings.observeActiveAddress(),
            repository.observeSyncMeta(),
            tickFlow,
        ) { queue, address, meta, now -> StateInput(queue, address, meta, now) }
            .flatMapLatest { (queue, address, meta, now) ->
                if (queue == null) {
                    flowOf(buildWithoutQueue(address, meta, now))
                } else {
                    val kyivToday = ScheduleTime.kyivDate(now)
                    val kyivTomorrow = ScheduleTime.plusDays(kyivToday, 1)
                    combine(
                        repository.observeDay(queue.id, kyivToday),
                        repository.observeDay(queue.id, kyivTomorrow),
                    ) { today, tomorrow ->
                        build(queue, today, tomorrow, meta, now, kyivToday, kyivTomorrow, address)
                    }
                }
            }
    }

    private fun buildWithoutQueue(
        address: AddressProfile?,
        meta: SyncMeta?,
        now: ZonedDateTime,
    ): HomeUiState = HomeUiState(
        queue = null,
        header = address?.let(format::addressHeader) ?: format.addressPrompt(),
        state = PowerState.NO_DATA,
        countdown = null,
        countdownCaption = null,
        today = null,
        tomorrow = null,
        todayDay = ScheduleTime.kyivDate(now),
        tomorrowDay = ScheduleTime.plusDays(ScheduleTime.kyivDate(now), 1),
        lastUpdatedLabel = "Оновлено —",
        isStale = false,
        sourceError = meta?.sourceStatus?.takeIf {
            it != SourceStatus.OK && it != SourceStatus.UNKNOWN
        },
        emergencyNote = null,
        nowMinute = ScheduleTime.minuteOfDay(now),
        staleNote = null,
        staleUpstreamNote = null,
        addressNote = addressNote(address, meta),
        city = address?.city,
        streetLine = address?.let(format::streetLine),
    )

    private fun build(
        queue: ua.outage.volyn.domain.model.Queue,
        today: ua.outage.volyn.domain.model.DaySchedule?,
        tomorrow: ua.outage.volyn.domain.model.DaySchedule?,
        meta: SyncMeta?,
        now: ZonedDateTime,
        todayDate: LocalDate,
        tomorrowDate: LocalDate,
        address: AddressProfile?,
    ): HomeUiState {
        val resolution = resolve(now, today, tomorrow, meta)
        val latestFetched = today?.fetchedAt ?: tomorrow?.fetchedAt ?: meta?.lastSuccessfulAt
        val label = latestFetched?.let { format.lastUpdated(it) } ?: format.noData()
        val publishedAt = publicationMarker(today, tomorrow)
        val nowMinute = ScheduleTime.minuteOfDay(now)
        val target = today?.intervals?.firstOrNull { it.contains(nowMinute) }
            ?: today?.intervals?.firstOrNull { it.startMinuteOfDay > nowMinute }
            ?: tomorrow?.intervals?.firstOrNull()

        val caption = when (resolution.state) {
            PowerState.OUTAGE_ACTIVE -> "Увімкнення через"
            PowerState.OUTAGE_SOON, PowerState.POWER_ON -> "Відключення через"
            else -> null
        }

        return HomeUiState(
            queue = queue,
            header = address?.let(format::addressHeader) ?: format.header(queue),
            state = resolution.state,
            countdown = if (resolution.state == PowerState.EMERGENCY ||
                resolution.state == PowerState.NO_DATA
            ) null else format.countdown(resolution.countdownMinutes),
            countdownCaption = caption,
            today = today,
            tomorrow = tomorrow,
            todayDay = todayDate,
            tomorrowDay = tomorrowDate,
            totalDarkLabel = resolution.totalDarkMinutes?.let { format.totalDark(it) },
            tomorrowTotalDarkLabel = tomorrow?.intervals
                ?.takeIf {
                    tomorrow.status == ua.outage.volyn.domain.model.DayStatus.PUBLISHED &&
                        (tomorrow.intervals.isNotEmpty() || tomorrow.source == ScheduleSource.FORM)
                }
                ?.sumOf { interval -> interval.durationMinutes }
                ?.let { format.dayTotalDark(shortDate(tomorrow.day), it) },
            lastUpdatedLabel = label,
            isStale = resolution.isStale,
            sourceError = meta?.sourceStatus?.takeIf {
                it != SourceStatus.OK && it != SourceStatus.UNKNOWN &&
                    it != SourceStatus.STALE_UPSTREAM
            },
            emergencyNote = if (resolution.state == PowerState.EMERGENCY) {
                format.emergencyCountdownUnavailable()
            } else null,
            nowMinute = nowMinute,
            staleNote = if (resolution.isStale) latestFetched?.let { format.staleNote(it) } else null,
            staleUpstreamNote = if (meta?.sourceStatus == SourceStatus.STALE_UPSTREAM) {
                format.staleUpstreamNote()
            } else null,
            addressNote = addressNote(address, meta),
            city = address?.city,
            streetLine = address?.let(format::streetLine),
            queueCode = queue.code,
            scheduleUpdatedLabel = format.updatedLine(
                latestFetched,
                publishedAt,
                Instant.fromEpochMilliseconds(now.toInstant().toEpochMilli()),
            ),
            endLabel = target?.let { format.until(it.endMinuteOfDay) },
        )
    }

    private fun addressNote(address: AddressProfile?, meta: SyncMeta?): String? {
        if (address?.isExempt == true) return format.addressExempt()
        return when (meta?.addressStatus) {
            "NO_MATCH" -> format.addressNotFound()
            "TIMEOUT", "HTTP_ERROR", "OFFLINE", "PARSE_ERROR" -> format.addressFormUnavailable()
            else -> null
        }
    }

    private fun shortDate(day: LocalDate): String =
        "${day.dayOfMonth.toString().padStart(2, '0')}." +
            day.monthNumber.toString().padStart(2, '0')

    private data class StateInput(
        val queue: ua.outage.volyn.domain.model.Queue?,
        val address: AddressProfile?,
        val meta: SyncMeta?,
        val now: ZonedDateTime,
    )
}
