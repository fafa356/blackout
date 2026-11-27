package ua.outage.volyn.domain.time

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import ua.outage.volyn.domain.repository.Clock
import java.time.ZonedDateTime

/** One tick per minute; the UI recomputes countdowns from the cached schedule. */
fun tickEveryMinute(clock: Clock): Flow<ZonedDateTime> = flow {
    while (currentCoroutineContext().isActive) {
        val now = clock.now().toEpochMilliseconds()
        emit(clock.kyivNow())
        // Align to the wall-clock minute so the countdown never drifts.
        delay(60_000L - (now % 60_000L))
    }
}
