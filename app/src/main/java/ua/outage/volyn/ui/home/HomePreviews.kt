package ua.outage.volyn.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.HomeUiState
import ua.outage.volyn.domain.model.OperatorId
import ua.outage.volyn.domain.model.OutageInterval
import ua.outage.volyn.domain.model.PowerState
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.model.SourceStatus
import ua.outage.volyn.ui.theme.OutageTheme

private val sampleQueue = Queue("volynoblenergo:1.1", OperatorId.VOLYNOBLENERGO, "1.1", "Луцьк")
private val fetched = Instant.parse("2026-11-20T16:05:00Z")

private fun sampleDay(intervals: List<OutageInterval>, status: DayStatus = DayStatus.PUBLISHED) =
    DaySchedule(
        day = LocalDate.parse("2026-11-20"),
        queueId = sampleQueue.id,
        status = status,
        sourceUpdatedAt = fetched,
        fetchedAt = fetched,
        sourceName = "preview",
        imageUrl = null,
        intervals = intervals,
    )

private fun sampleState(
    state: PowerState,
    countdown: String?,
    caption: String?,
    intervals: List<OutageInterval>,
    nowMinute: Int = 1115,
    staleNote: String? = null,
    sourceError: SourceStatus? = null,
    queue: Queue? = sampleQueue,
) = HomeUiState(
    queue = queue,
    header = queue?.header ?: "Введіть адресу",
    state = state,
    countdown = countdown,
    countdownCaption = caption,
    today = if (queue != null) sampleDay(intervals) else null,
    tomorrow = null,
    todayDay = LocalDate.parse("2026-11-20"),
    tomorrowDay = LocalDate.parse("2026-11-21"),
    lastUpdatedLabel = "Оновлено 18:05",
    isStale = staleNote != null,
    sourceError = sourceError,
    emergencyNote = if (state == PowerState.EMERGENCY) "Час повернення невідомий" else null,
    nowMinute = nowMinute,
    staleNote = staleNote,
    staleUpstreamNote = null,
    city = "Луцьк",
    streetLine = "Лесі Українки, 61",
    queueCode = "1.1",
    scheduleUpdatedLabel = "Оновлено 18:05 · графік від 20:00",
    endLabel = "до 21:30",
)

private val evening = OutageInterval(1230, 1440)
private val morning = OutageInterval(570, 810)

@Preview(showBackground = true, name = "Світло є")
@Composable
private fun PreviewPowerOn() {
    OutageTheme {
        HomeScreen(
            state = HomeScreenState(
                sampleState(PowerState.POWER_ON, "00:23", "Відключення через", listOf(morning, evening)),
            ),
            onRefresh = {},
            onOpenAddresses = {},
        )
    }
}

@Preview(showBackground = true, name = "Відключення триває")
@Composable
private fun PreviewOutageActive() {
    OutageTheme {
        HomeScreen(
            state = HomeScreenState(
                sampleState(PowerState.OUTAGE_ACTIVE, "01:47", "Увімкнення через", listOf(evening), nowMinute = 1353),
            ),
            onRefresh = {},
            onOpenAddresses = {},
        )
    }
}

@Preview(showBackground = true, name = "Аварія")
@Composable
private fun PreviewEmergency() {
    OutageTheme {
        HomeScreen(
            state = HomeScreenState(
                sampleState(PowerState.EMERGENCY, null, null, listOf(evening)),
            ),
            onRefresh = {},
            onOpenAddresses = {},
        )
    }
}

@Preview(showBackground = true, name = "Застарілий кеш")
@Composable
private fun PreviewStale() {
    OutageTheme {
        HomeScreen(
            state = HomeScreenState(
                sampleState(
                    PowerState.POWER_ON, "00:23", "Відключення через", listOf(evening),
                    staleNote = "Дані від 17:58 — можуть бути застарілими",
                ),
            ),
            onRefresh = {},
            onOpenAddresses = {},
        )
    }
}

@Preview(showBackground = true, name = "Помилка джерела")
@Composable
private fun PreviewError() {
    OutageTheme {
        HomeScreen(
            state = HomeScreenState(
                sampleState(
                    PowerState.POWER_ON, "00:23", "Відключення через", listOf(evening),
                    sourceError = SourceStatus.TIMEOUT,
                ),
            ),
            onRefresh = {},
            onOpenAddresses = {},
        )
    }
}

@Preview(showBackground = true, name = "Онбординг")
@Composable
private fun PreviewNoQueue() {
    OutageTheme {
        HomeScreen(state = HomeScreenState(), onRefresh = {}, onOpenAddresses = {})
    }
}
