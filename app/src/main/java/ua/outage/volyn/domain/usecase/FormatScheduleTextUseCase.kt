package ua.outage.volyn.domain.usecase

import kotlinx.datetime.Instant
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.domain.model.OutageInterval
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.time.ScheduleTime

/** All user-visible strings come from here so the screen and the widget read identically. */
class FormatScheduleTextUseCase {

    fun timeRange(interval: OutageInterval): String =
        "${ScheduleTime.formatMinute(interval.startMinuteOfDay)}–" +
            ScheduleTime.formatMinute(interval.endMinuteOfDay)

    fun duration(minutes: Int): String = ScheduleTime.formatDuration(minutes)

    fun header(queue: Queue): String = queue.header

    fun totalDark(minutes: Int): String =
        "Усього без світла: ${ScheduleTime.formatDuration(minutes)}"

    fun notPublished(dayLabel: String): String = "Графік на $dayLabel ще не опубліковано"

    fun dayTotalDark(dayLabel: String, minutes: Int): String =
        "$dayLabel без світла: ${ScheduleTime.formatDuration(minutes)}"

    fun noData(): String = "Дані відсутні — перевірте пізніше"

    fun lastUpdated(fetchedAt: Instant): String =
        "Оновлено ${ScheduleTime.formatMinute(ScheduleTime.minuteOfDay(fetchedAt))}"

    /**
     * Exactly one publication marker — from the source that supplied the shown day.
     * A marker in the future (wrong offset on the operator side) or from another
     * date must not be printed as a bare HH:mm: it reads as a future publication.
     */
    fun updatedLine(fetchedAt: Instant?, publishedAt: Instant?, now: Instant? = null): String {
        val fetched = fetchedAt?.let { lastUpdated(it) }
        val published = publishedAt?.let { marker ->
            val future = now != null &&
                marker.toEpochMilliseconds() > now.toEpochMilliseconds() + FUTURE_MARKER_TOLERANCE_MS
            if (future) return@let null
            val prefix = if (now != null && ScheduleTime.kyivDate(marker) != ScheduleTime.kyivDate(now)) {
                "${ScheduleTime.shortDate(ScheduleTime.kyivDate(marker))} "
            } else {
                ""
            }
            "графік від $prefix${ScheduleTime.formatMinute(ScheduleTime.minuteOfDay(marker))}"
        }
        return listOfNotNull(fetched, published).joinToString(" · ").ifBlank { noData() }
    }

    private companion object {
        const val FUTURE_MARKER_TOLERANCE_MS = 2 * 60_000L
    }

    fun until(minute: Int): String =
        "до ${ScheduleTime.formatMinute(minute)}"

    fun todayTitle(minutes: Int?): String = if (minutes == null || minutes == 0) {
        "Сьогодні · без відключень"
    } else {
        "Сьогодні · ${ScheduleTime.formatDuration(minutes)} без світла"
    }

    fun tomorrowTitle(minutes: Int?): String = if (minutes == null || minutes == 0) {
        "Завтра"
    } else {
        "Завтра · ${ScheduleTime.formatDuration(minutes)} без світла"
    }

    fun pastHeader(count: Int): String = "Було сьогодні ($count)"

    fun noMoreToday(): String = "На сьогодні відключень більше немає"

    /** Shape of the rest of the day without a 24-hour axis. */
    fun dayEndsClear(minute: Int): String =
        "Після ${ScheduleTime.formatMinute(minute)} — без відключень"

    fun activeStatus(): String = "Триває"

    fun staleUpstreamNote(): String =
        "Офіційний графік оновився, але джерело ще показує старі дані. Перевірте пізніше."

    fun countdown(minutes: Int?): String? = minutes?.let {
        val hours = it / 60
        val rest = it % 60
        "${hours.toString().padStart(2, '0')}:${rest.toString().padStart(2, '0')}"
    }

    fun emergencyCountdownUnavailable(): String = "Час повернення невідомий"

    fun staleNote(fetchedAt: Instant): String =
        "Дані від ${ScheduleTime.formatMinute(ScheduleTime.minuteOfDay(fetchedAt))} — можуть бути застарілими"
    fun addressHeader(profile: AddressProfile): String =
        "${profile.city} · ${profile.street}, ${profile.house}"

    fun streetLine(profile: AddressProfile): String = "${profile.street}, ${profile.house}"

    fun addressExempt(): String = "За цією адресою відключень за графіком немає"

    fun addressNotFound(): String =
        "Адресу не знайдено. Перевірте назву вулиці й будинку"

    fun addressFormUnavailable(): String =
        "Офіційний сайт недоступний. Показано останні дані"

    fun addressPrompt(): String = "Введіть адресу"

    fun queueLabel(code: String): String = "Черга $code"

    fun addressCityHint(): String = "Населений пункт"

    fun addressStreetHint(): String = "Вулиця"

    fun addressHouseHint(): String = "Будинок"

    fun addressCheck(): String = "Перевірити"

    fun addressesTitle(): String = "Мої адреси"

    fun addressAdd(): String = "Додати адресу"

    fun addressNameHint(): String = "Назва адреси"

    fun addressSave(): String = "Зберегти адресу"

    fun addressDelete(): String = "Видалити"

    /** Only shown when the official form cannot resolve an address at all. */
    fun manualQueue(): String = "Обрати чергу вручну"
}
