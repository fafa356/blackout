package ua.outage.volyn.domain.time

import kotlinx.datetime.Instant
import ua.outage.volyn.domain.repository.Clock
import java.time.ZonedDateTime

class SystemClock : Clock {
    override fun now(): Instant = Instant.fromEpochMilliseconds(System.currentTimeMillis())

    override fun kyivNow(): ZonedDateTime = ZonedDateTime.now(ScheduleTime.KYIV_ZONE_ID)
}
