package ua.outage.volyn.widget

import kotlinx.datetime.LocalDate
import ua.outage.volyn.domain.model.HomeUiState
import ua.outage.volyn.domain.model.PowerState
import ua.outage.volyn.domain.usecase.FormatScheduleTextUseCase

data class WidgetUiState(
    val header: String,
    val statusIcon: String,
    val statusLabel: String,
    val countdown: String?,
    val countdownCaption: String?,
    val note: String?,
    val todayLabel: String?,
    val tomorrowLabel: String?,
    val tomorrowTotalLabel: String?,
    val lastUpdated: String,
    val scheduleUpdatedLabel: String? = null,
    val deepLink: String,
    val compactDetail: String,
)

/** Pure mapping: one widget string set, shared by 2x1 and 4x2 layouts. */
class WidgetStateMapper(private val formatter: FormatScheduleTextUseCase) {

    fun map(home: HomeUiState): WidgetUiState {
        val (icon, label) = when (home.state) {
            PowerState.POWER_ON -> "⚡" to "СВІТЛО Є"
            PowerState.OUTAGE_SOON -> "⏰" to "ВІДКЛЮЧЕННЯ ЧЕРЕЗ"
            PowerState.OUTAGE_ACTIVE -> "⚡̸" to "ВІДКЛЮЧЕННЯ ТРИВАЄ"
            PowerState.EMERGENCY -> "⚠" to "АВАРІЙНЕ ВІДКЛЮЧЕННЯ"
            PowerState.NO_DATA -> "ℹ" to "ДАНІ ВІДСУТНІ"
        }

        val note = when {
            home.staleNote != null -> home.staleNote
            home.sourceError != null -> "Немає зв'язку з джерелом"
            home.state == PowerState.NO_DATA && home.queue != null ->
                formatter.noData()
            else -> null
        }

        val nextToday = home.today?.intervals?.firstOrNull { it.startMinuteOfDay > home.nowMinute }
        val activeToday = home.today?.intervals?.firstOrNull { it.contains(home.nowMinute) }
        val next = nextToday ?: activeToday ?: home.tomorrow?.intervals?.firstOrNull()
        val nextStart = next?.startMinuteOfDay

        val todayLabel = when {
            nextToday != null -> "Сьогодні ${formatter.timeRange(nextToday)}"
            activeToday != null -> "Сьогодні ${formatter.timeRange(activeToday)}"
            home.today != null -> "Сьогодні більше не відключать"
            else -> null
        }

        val tomorrowDate = shortDate(home.tomorrow?.day ?: home.tomorrowDay)
        val tomorrowLabel = when {
            home.tomorrow == null ||
                home.tomorrow.intervals.isEmpty() -> formatter.notPublished(tomorrowDate)
            else -> home.tomorrow.intervals.first().let {
                "$tomorrowDate ${formatter.timeRange(it)}"
            }
        }

        return WidgetUiState(
            header = home.header,
            statusIcon = icon,
            statusLabel = label,
            countdown = home.countdown,
            countdownCaption = home.countdownCaption,
            note = note,
            todayLabel = todayLabel,
            tomorrowLabel = tomorrowLabel,
            tomorrowTotalLabel = home.tomorrowTotalDarkLabel,
            lastUpdated = home.scheduleUpdatedLabel ?: home.lastUpdatedLabel,
            scheduleUpdatedLabel = home.scheduleUpdatedLabel,
            deepLink = deepLink(home.queue?.id, nextStart),
            compactDetail = note ?: next?.let {
                "${if (nextToday != null || activeToday != null) "Сьогодні" else tomorrowDate} " +
                    formatter.timeRange(it)
            } ?: home.lastUpdatedLabel,
        )
    }

    companion object {
        private fun shortDate(day: LocalDate?): String = day?.let {
            "${it.dayOfMonth.toString().padStart(2, '0')}." +
                it.monthNumber.toString().padStart(2, '0')
        } ?: "—"

        fun deepLink(queueId: String?, highlightStart: Int? = null): String {
            val encoded = queueId?.replace(":", "%3A")?.replace("/", "%2F").orEmpty()
            val base = "outage://queue/$encoded"
            return if (highlightStart != null) "$base?highlightStart=$highlightStart" else base
        }
    }
}
