package ua.outage.volyn

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.data.remote.ScheduleHasher
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.IntervalKind
import ua.outage.volyn.domain.model.OutageInterval

class ScheduleHasherTest {
    private val fetched = Instant.parse("2026-11-20T19:00:00Z")

    private fun schedule(
        day: String = "2026-11-20",
        status: DayStatus = DayStatus.PUBLISHED,
        intervals: List<OutageInterval> = listOf(OutageInterval(1230, 1440)),
    ) = DaySchedule(
        day = LocalDate.parse(day),
        queueId = "volynoblenergo:5.1",
        status = status,
        sourceUpdatedAt = null,
        fetchedAt = fetched,
        sourceName = "test",
        imageUrl = null,
        intervals = intervals,
    )

    @Test
    fun `hash is 64-bit hex and deterministic`() {
        val hash = ScheduleHasher.hash(schedule())
        assertEquals(16, hash.length)
        assertTrue(hash.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(hash, ScheduleHasher.hash(schedule()))
    }

    @Test
    fun `day and status are part of the hash`() {
        assertNotEquals(
            ScheduleHasher.hash(schedule()),
            ScheduleHasher.hash(schedule(day = "2026-11-21")),
        )
        assertNotEquals(
            ScheduleHasher.hash(schedule()),
            ScheduleHasher.hash(schedule(status = DayStatus.NOT_PUBLISHED)),
        )
    }

    @Test
    fun `interval kind is part of the hash`() {
        val planned = schedule(intervals = listOf(OutageInterval(1230, 1440)))
        val possible = schedule(
            intervals = listOf(
                OutageInterval(1230, 1440, IntervalKind.POSSIBLE_FIRST_HALF),
            ),
        )
        assertNotEquals(ScheduleHasher.hash(planned), ScheduleHasher.hash(possible))
    }

    @Test
    fun `NOT_PUBLISHED with no intervals differs from PUBLISHED with no intervals`() {
        assertNotEquals(
            ScheduleHasher.hash(schedule(status = DayStatus.NOT_PUBLISHED, intervals = emptyList())),
            ScheduleHasher.hash(schedule(status = DayStatus.PUBLISHED, intervals = emptyList())),
        )
    }

    @Test
    fun `order of intervals does not change the hash`() {
        val first = schedule(
            intervals = listOf(OutageInterval(1230, 1440), OutageInterval(210, 420)),
        )
        val second = schedule(
            intervals = listOf(OutageInterval(210, 420), OutageInterval(1230, 1440)),
        )
        assertEquals(ScheduleHasher.hash(first), ScheduleHasher.hash(second))
    }

    @Test
    fun `different interval sets produce different hashes`() {
        assertNotEquals(
            ScheduleHasher.hash(schedule(intervals = listOf(OutageInterval(1230, 1440)))),
            ScheduleHasher.hash(schedule(intervals = listOf(OutageInterval(1200, 1440)))),
        )
    }
}
