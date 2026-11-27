package ua.outage.volyn.data.remote

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import ua.outage.volyn.domain.model.OutageInterval

/** Explicit state of every interaction with the official HTML forms. */
enum class AddressFormState {
    OK,
    NOT_PUBLISHED,
    NO_MATCH,
    TIMEOUT,
    HTTP_ERROR,
    PARSE_ERROR,
    OFFLINE,
}

/** Raw server response plus the dates offered by the form's date selector. */
data class RawFormResponse(
    val html: String,
    val availableDates: List<LocalDate>,
    val fetchedAt: Instant,
    val state: AddressFormState = AddressFormState.OK,
)

/** One queue's intervals for one day, extracted from the official schedule table. */
data class OfficialDayResult(
    val day: LocalDate,
    val queueId: String,
    val intervals: List<OutageInterval>,
    val houses: Set<String>,
    val marker: Instant?,
    val fetchedAt: Instant,
)

/** Result of parsing the schedule form. NO_MATCH is raw; the repository decides
 * whether it means "not published yet" or "address not found" (see plan 1.7). */
data class FormParseResult(
    val state: AddressFormState,
    val results: List<OfficialDayResult>,
    val marker: Instant?,
)

/** A single house-to-queue mapping from the "determine queue by address" form. */
data class AddressQueueRow(
    val district: String,
    val city: String,
    val street: String,
    val houses: Set<String>,
    val queueId: String?,
    val gavQueue: String?,
)

data class AddressQueueParseResult(
    val state: AddressFormState,
    val rows: List<AddressQueueRow>,
) {
    companion object {
        fun empty(state: AddressFormState) = AddressQueueParseResult(state, emptyList())
    }
}
