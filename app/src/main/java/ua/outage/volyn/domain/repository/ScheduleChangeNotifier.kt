package ua.outage.volyn.domain.repository

import kotlinx.datetime.LocalDate
import ua.outage.volyn.domain.model.Queue

enum class ScheduleChangeKind { UPDATED, PUBLISHED }

/** Domain seam so change detection can be unit-tested without Android. */
interface ScheduleChangeNotifier {
    suspend fun notify(
        queue: Queue,
        day: LocalDate,
        kind: ScheduleChangeKind,
        highlightStart: Int?,
    )
}
