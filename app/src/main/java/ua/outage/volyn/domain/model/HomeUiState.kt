package ua.outage.volyn.domain.model

import kotlinx.datetime.LocalDate

/** Single state consumed by the Compose screen and the Glance widget. */
data class HomeUiState(
    val queue: Queue?,
    val header: String,
    val state: PowerState,
    val countdown: String?,
    val countdownCaption: String?,
    val today: DaySchedule?,
    val tomorrow: DaySchedule?,
    val todayDay: LocalDate?,
    val tomorrowDay: LocalDate?,
    val totalDarkLabel: String? = null,
    val tomorrowTotalDarkLabel: String? = null,
    val lastUpdatedLabel: String,
    val isStale: Boolean,
    val sourceError: SourceStatus?,
    val emergencyNote: String?,
    val nowMinute: Int,
    val staleNote: String?,
    val staleUpstreamNote: String?,
    val addressNote: String? = null,
    val city: String? = null,
    val streetLine: String? = null,
    val queueCode: String? = null,
    val scheduleUpdatedLabel: String? = null,
    val endLabel: String? = null,
) {
    companion object {
        val EMPTY = HomeUiState(
            queue = null,
            header = "Введіть адресу",
            state = PowerState.NO_DATA,
            countdown = null,
            countdownCaption = null,
            today = null,
            tomorrow = null,
            todayDay = null,
            tomorrowDay = null,
            lastUpdatedLabel = "Оновлено —",
            isStale = false,
            sourceError = null,
            emergencyNote = null,
            nowMinute = 0,
            staleNote = null,
            staleUpstreamNote = null,
        )
    }
}
