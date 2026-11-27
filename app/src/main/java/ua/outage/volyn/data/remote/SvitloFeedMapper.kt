package ua.outage.volyn.data.remote

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.IntervalKind
import ua.outage.volyn.domain.model.OperatorId
import ua.outage.volyn.domain.model.OutageInterval
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.time.ScheduleTime

/**
 * Maps the real Volyn payload into the app's normalized models.
 *
 * Verified upstream contract (svitlo.live JSON proxy, 20.11.2026):
 * - slot value 1 = power on, 2 = outage (confirmed in the HA integration source);
 * - slots are 30 minutes, keys "HH:MM", last slot of the day is "23:30";
 * - tomorrow may be absent or partially filled.
 */
class SvitloFeedMapper {

    fun map(dto: SvitloFeedDto, fetchedAt: Instant): NormalizedFeed {
        val today = dto.date_today?.takeIf { it.isNotBlank() }
            ?: throw FeedParseException("Missing date_today")
        runCatching { LocalDate.parse(today) }
            .onFailure { throw FeedParseException("Invalid date_today: $today") }

        val region = dto.regions.firstOrNull { it.cpu == REGION_CPU }
            ?: throw FeedParseException("Region $REGION_CPU not found in payload")

        val locality = region.name_ua?.takeIf { it.isNotBlank() }?.trim() ?: "Волинь"
        val displayLocality = if (locality.contains("область", ignoreCase = true)) {
            locality
        } else "$locality область"

        val queues = mutableListOf<Queue>()
        val schedules = mutableListOf<DaySchedule>()

        (region.schedule ?: emptyMap()).forEach { (code, dates) ->
            if (!QUEUE_CODE.matches(code)) return@forEach
            val queue = Queue(
                Queue.buildId(OperatorId.VOLYNOBLENERGO, code),
                OperatorId.VOLYNOBLENERGO,
                code,
                displayLocality,
            )
            queues += queue

            mapDay(dates[today], today, queue, fetchedAt, isTomorrow = false)?.let { schedules += it }
            val tomorrow = dto.date_tomorrow
            if (!tomorrow.isNullOrBlank()) {
                mapDay(dates[tomorrow], tomorrow, queue, fetchedAt, isTomorrow = true)?.let { schedules += it }
            }
        }

        if (queues.isEmpty()) throw FeedParseException("No valid queues for $REGION_CPU")

        return NormalizedFeed(
            operators = listOf(OperatorId.VOLYNOBLENERGO to OperatorId.VOLYNOBLENERGO.displayName),
            queues = queues.sortedBy { it.code },
            schedules = schedules,
        )
    }

    private fun mapDay(
        slots: Map<String, Int>?,
        day: String,
        queue: Queue,
        fetchedAt: Instant,
        isTomorrow: Boolean,
    ): DaySchedule? {
        runCatching { LocalDate.parse(day) }
            .onFailure { throw FeedParseException("Invalid schedule date: $day") }

        if (slots == null) {
            // An unpublished tomorrow is an expected state, not an error.
            return if (isTomorrow) {
                DaySchedule(
                    day = LocalDate.parse(day),
                    queueId = queue.id,
                    status = DayStatus.NOT_PUBLISHED,
                    sourceUpdatedAt = null,
                    fetchedAt = fetchedAt,
                    sourceName = SOURCE_NAME,
                    imageUrl = null,
                    intervals = emptyList(),
                )
            } else null
        }

        return DaySchedule(
            day = LocalDate.parse(day),
            queueId = queue.id,
            status = DayStatus.PUBLISHED,
            sourceUpdatedAt = null,
            fetchedAt = fetchedAt,
            sourceName = SOURCE_NAME,
            imageUrl = null,
            intervals = mergeOutages(slots),
        )
    }

    /** Convert consecutive 30-minute "off" slots into intervals; 23:30 -> 1440 ("24:00"). */
    internal fun mergeOutages(slots: Map<String, Int>): List<OutageInterval> {
        val starts = slots.filter { it.value == OUTAGE_CODE }
            .keys
            .mapNotNull { parseMinute(it) }
            .sorted()

        val result = mutableListOf<OutageInterval>()
        var start: Int? = null
        var end: Int? = null
        starts.forEach { minute ->
            if (start == null) {
                start = minute
                end = minute + SLOT_MINUTES
            } else if (minute == end) {
                end = minute + SLOT_MINUTES
            } else {
                result += OutageInterval(start!!, end!!, IntervalKind.PLANNED)
                start = minute
                end = minute + SLOT_MINUTES
            }
        }
        if (start != null) result += OutageInterval(start!!, end!!, IntervalKind.PLANNED)
        return result.sortedBy { it.startMinuteOfDay }
    }

    private fun parseMinute(slot: String): Int? {
        val parts = slot.split(":")
        if (parts.size != 2) return null
        val hour = parts[0].toIntOrNull() ?: return null
        val minute = parts[1].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        val total = hour * 60 + minute
        if (total + SLOT_MINUTES > ScheduleTime.MINUTES_PER_DAY) return null
        return total
    }

    private companion object {
        const val REGION_CPU = "volinska-oblast"
        const val SOURCE_NAME = "svitlo.live proxy (Волиньобленерго)"
        const val OUTAGE_CODE = 2
        const val SLOT_MINUTES = 30
        val QUEUE_CODE = Regex("^\\d\\.\\d$")
    }
}
