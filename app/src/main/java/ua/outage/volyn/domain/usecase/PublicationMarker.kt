package ua.outage.volyn.domain.usecase

import kotlinx.datetime.Instant
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.ScheduleSource

/**
 * The site's "Оновлено" marker belongs to the official form. The proxy has its
 * own (often older) marker from a different endpoint. Prefer a FORM-sourced day
 * even when today came from the proxy — otherwise two saved streets show two
 * different publication times for the same site update.
 */
internal fun publicationMarker(today: DaySchedule?, tomorrow: DaySchedule?): Instant? {
    val days = listOfNotNull(today, tomorrow)
    return days.firstOrNull { it.source == ScheduleSource.FORM }?.sourceUpdatedAt
        ?: today?.sourceUpdatedAt
        ?: tomorrow?.sourceUpdatedAt
}
