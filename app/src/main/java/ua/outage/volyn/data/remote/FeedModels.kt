package ua.outage.volyn.data.remote

import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.OperatorId
import ua.outage.volyn.domain.model.Queue

class FeedParseException(message: String) : Exception(message)

/** Normalized feed produced by the live source parser and consumed by the repository. */
data class NormalizedFeed(
    val operators: List<Pair<OperatorId, String>>,
    val queues: List<Queue>,
    val schedules: List<DaySchedule>,
)
