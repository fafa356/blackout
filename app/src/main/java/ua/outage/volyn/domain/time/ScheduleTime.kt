package ua.outage.volyn.domain.time

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

object ScheduleTime {
    const val MINUTES_PER_DAY = 24 * 60
    val KYIV_ZONE_ID: ZoneId = ZoneId.of("Europe/Kyiv")
    val KYIV_TIME_ZONE: TimeZone = TimeZone.of("Europe/Kyiv")

    fun minuteOfDay(zoned: ZonedDateTime): Int = zoned.hour * 60 + zoned.minute

    fun minuteOfDay(instant: Instant): Int {
        val local = instant.toLocalDateTime(KYIV_TIME_ZONE)
        return local.hour * 60 + local.minute
    }

    fun kyivDate(zoned: ZonedDateTime): LocalDate =
        LocalDate.parse(zoned.toLocalDate().toString())

    fun kyivDate(instant: Instant): LocalDate =
        instant.toLocalDateTime(KYIV_TIME_ZONE).date

    /** DD.MM — used only when a publication marker is not from today. */
    fun shortDate(date: LocalDate): String =
        "${date.dayOfMonth.toString().padStart(2, '0')}." +
            date.monthNumber.toString().padStart(2, '0')

    fun plusDays(date: LocalDate, days: Long): LocalDate =
        LocalDate.parse(java.time.LocalDate.parse(date.toString()).plusDays(days).toString())

    /** 0 -> "00:00", 1230 -> "20:30", 1440 -> "24:00". */
    fun formatMinute(minute: Int): String {
        val safe = minute.coerceIn(0, MINUTES_PER_DAY)
        val hours = safe / 60
        val minutes = safe % 60
        return "${hours.toString().padStart(2, '0')}:${minutes.toString().padStart(2, '0')}"
    }

    /** "3 год 30 хв", "4 год", "30 хв". Always Ukrainian words, no abbreviations. */
    fun formatDuration(minutes: Int): String {
        if (minutes <= 0) return "0 хв"
        val hours = minutes / 60
        val rest = minutes % 60
        return when {
            hours > 0 && rest > 0 -> "$hours год $rest хв"
            hours > 0 -> "$hours год"
            else -> "$rest хв"
        }
    }
}
