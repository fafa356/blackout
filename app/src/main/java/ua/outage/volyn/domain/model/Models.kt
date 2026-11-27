package ua.outage.volyn.domain.model

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate

/** Operators serving Volyn oblast. Both have queues 1.1 … 6.2, so queue ids are composite. */
enum class OperatorId(val rawId: String, val displayName: String) {
    VOLYNOBLENERGO("volynoblenergo", "ПрАТ «Волиньобленерго»"),
    UKRZALIZNYTSIA("ukrzaliznytsia", "АТ «Укрзалізниця»");

    companion object {
        fun fromRaw(raw: String?): OperatorId? = entries.firstOrNull { it.rawId == raw }
    }
}

data class Queue(
    val id: String,
    val operator: OperatorId,
    val code: String,
    val localityName: String,
) {
    val header: String get() = "$localityName · Черга $code"

    companion object {
        fun buildId(operator: OperatorId, code: String): String = "${operator.rawId}:$code"
    }
}

enum class IntervalKind {
    PLANNED,
    POSSIBLE_FIRST_HALF,
    POSSIBLE_SECOND_HALF,
    EMERGENCY,
}

/**
 * Wall-clock interval inside one Kyiv-local day.
 * [endMinuteOfDay] may be 1440, which means "24:00".
 */
data class OutageInterval(
    val startMinuteOfDay: Int,
    val endMinuteOfDay: Int,
    val kind: IntervalKind = IntervalKind.PLANNED,
) {
    val durationMinutes: Int get() = endMinuteOfDay - startMinuteOfDay

    fun contains(minuteOfDay: Int): Boolean =
        minuteOfDay >= startMinuteOfDay && minuteOfDay < endMinuteOfDay
}

enum class DayStatus { PUBLISHED, NOT_PUBLISHED, STALE, SOURCE_ERROR }

enum class SourceStatus { OK, STALE_UPSTREAM, TIMEOUT, HTTP_ERROR, PARSE_ERROR, UNKNOWN }

enum class ScheduleSource { FORM, PROXY }

data class DaySchedule(
    val day: LocalDate,
    val queueId: String,
    val status: DayStatus,
    val sourceUpdatedAt: Instant?,
    val fetchedAt: Instant,
    val sourceName: String,
    val imageUrl: String?,
    val intervals: List<OutageInterval>,
    val source: ScheduleSource = ScheduleSource.PROXY,
)

/** Verified through the official "queue by address" form; one of several saved places. */
data class AddressProfile(
    val id: String = "",
    val label: String = "",
    val city: String,
    val street: String,
    val house: String,
    val queueId: String?,
    val gpvQueueCode: String?,
    val isExempt: Boolean,
    val verifiedAt: Instant,
)

data class SyncMeta(
    val lastFetchedAt: Instant?,
    val lastSuccessfulAt: Instant?,
    val sourceStatus: SourceStatus,
    val consecutiveFailures: Int,
    val schemaVersion: Int?,
    val officialPublishedAt: Instant? = null,
    val officialImageUrl: String? = null,
    val lastMatchedOfficialAt: Instant? = null,
    val formPublishedAt: Instant? = null,
    val formLastMatchedAt: Instant? = null,
    val addressStatus: String? = null,
) {
    companion object {
        val EMPTY = SyncMeta(null, null, SourceStatus.UNKNOWN, 0, null)
    }
}

enum class PowerState {
    POWER_ON,
    OUTAGE_SOON,
    OUTAGE_ACTIVE,
    EMERGENCY,
    NO_DATA,
}

enum class Freshness { FRESH, STALE, EXPIRED, NO_DATA }
