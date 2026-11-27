package ua.outage.volyn.ui.home

import ua.outage.volyn.domain.model.AddressProfile

/**
 * A deep link may only point at a queue that belongs to one of the saved
 * addresses. Otherwise it would replace the queue derived from the active
 * address and desynchronise the header, the schedule and the reminders.
 */
internal fun addressForQueue(
    addresses: List<AddressProfile>,
    queueId: String?,
): AddressProfile? = if (queueId.isNullOrBlank()) {
    null
} else {
    addresses.firstOrNull { it.queueId == queueId }
}
