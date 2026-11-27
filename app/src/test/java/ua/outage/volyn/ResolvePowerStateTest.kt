package ua.outage.volyn

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.IntervalKind
import ua.outage.volyn.domain.model.OutageInterval
import ua.outage.volyn.domain.model.PowerState
import ua.outage.volyn.domain.model.SourceStatus
import ua.outage.volyn.domain.model.SyncMeta
import ua.outage.volyn.domain.time.ScheduleTime
import ua.outage.volyn.domain.usecase.ResolvePowerStateUseCase
import java.time.ZonedDateTime

class ResolvePowerStateTest {
    private val useCase = ResolvePowerStateUseCase()
    private val fetched = Instant.parse("2026-11-20T15:00:00Z")

    private fun at(date: String, hour: Int, minute: Int = 0): ZonedDateTime =
        java.time.LocalDate.parse(date).atTime(hour, minute).atZone(ScheduleTime.KYIV_ZONE_ID)

    private fun schedule(
        day: String,
        vararg intervals: OutageInterval,
        status: DayStatus = DayStatus.PUBLISHED,
        fetchedAt: Instant = fetched,
    ) = DaySchedule(
        day = LocalDate.parse(day),
        queueId = "volynoblenergo:1.1",
        status = status,
        sourceUpdatedAt = fetched,
        fetchedAt = fetchedAt,
        sourceName = "test",
        imageUrl = null,
        intervals = intervals.toList(),
    )

    private fun meta(fetchedAt: Instant = fetched) = SyncMeta(
        lastFetchedAt = fetchedAt,
        lastSuccessfulAt = fetchedAt,
        sourceStatus = SourceStatus.OK,
        consecutiveFailures = 0,
        schemaVersion = 1,
    )

    private val evening = OutageInterval(1230, 1440) // 20:30 – 24:00

    @Test
    fun `outage soon when next interval is within threshold`() {
        val result = useCase(at("2026-11-20", 20, 7), schedule("2026-11-20", evening), null, meta())
        assertEquals(PowerState.OUTAGE_SOON, result.state)
        assertEquals(23, result.countdownMinutes)
    }

    @Test
    fun `power on when next interval is far away`() {
        val result = useCase(at("2026-11-20", 12, 0), schedule("2026-11-20", evening), null, meta())
        assertEquals(PowerState.POWER_ON, result.state)
        assertEquals(510, result.countdownMinutes)
    }

    @Test
    fun `outage active and countdown to restoration`() {
        val result = useCase(at("2026-11-20", 22, 13), schedule("2026-11-20", evening), null, meta())
        assertEquals(PowerState.OUTAGE_ACTIVE, result.state)
        assertEquals(107, result.countdownMinutes)
        assertEquals(210, result.totalDarkMinutes)
    }

    @Test
    fun `interval ending at 24h contains 23_59 and ends at midnight`() {
        val result = useCase(at("2026-11-20", 23, 59), schedule("2026-11-20", evening), null, meta())
        assertEquals(PowerState.OUTAGE_ACTIVE, result.state)
        assertEquals(1, result.countdownMinutes)
    }

    @Test
    fun `midnight rollover uses new day schedule without network`() {
        val morning = OutageInterval(570, 810) // 09:30 – 13:30
        val yesterday = schedule("2026-11-19", evening)
        val today = schedule("2026-11-20", morning)
        val result = useCase(at("2026-11-20", 0, 0), today, yesterday, meta())
        assertEquals(PowerState.POWER_ON, result.state)
        assertEquals(570, result.countdownMinutes)
    }

    @Test
    fun `tomorrow interval is counted from midnight`() {
        val early = OutageInterval(60, 180) // 01:00 – 03:00
        val result = useCase(
            at("2026-11-20", 23, 0),
            schedule("2026-11-20"),
            schedule("2026-11-21", early),
            meta(),
        )
        assertEquals(PowerState.POWER_ON, result.state)
        assertEquals(120, result.countdownMinutes)
    }

    @Test
    fun `missing tomorrow schedule is not an error`() {
        val result = useCase(at("2026-11-20", 12, 0), schedule("2026-11-20", evening), null, meta())
        assertEquals(PowerState.POWER_ON, result.state)
    }

    @Test
    fun `no data never reports power on`() {
        val result = useCase(at("2026-11-20", 12, 0), null, null, null)
        assertEquals(PowerState.NO_DATA, result.state)
        assertNull(result.countdownMinutes)
    }

    @Test
    fun `stale cache is flagged`() {
        val old = Instant.parse("2026-11-20T10:00:00Z")
        val result = useCase(at("2026-11-20", 15, 0), schedule("2026-11-20", evening), null, meta(old))
        assertTrue(result.isStale)
        assertEquals(PowerState.POWER_ON, result.state)
    }

    @Test
    fun `expired cache is flagged`() {
        val old = Instant.parse("2026-11-18T10:00:00Z")
        val result = useCase(at("2026-11-20", 15, 0), schedule("2026-11-20", evening), null, meta(old))
        assertTrue(result.isStale)
    }

    @Test
    fun `emergency has no countdown even when a planned interval exists`() {
        val result = useCase(
            at("2026-11-20", 22, 0),
            schedule("2026-11-20", evening),
            null,
            meta(Instant.parse("2026-11-20T20:00:00Z")),
            emergencyActive = true,
        )
        assertEquals(PowerState.EMERGENCY, result.state)
        assertNull(result.countdownMinutes)
        assertFalse(result.isStale)
    }

    @Test
    fun `possible intervals are treated as dark for state`() {
        val possible = OutageInterval(1230, 1440, IntervalKind.POSSIBLE_FIRST_HALF)
        val result = useCase(at("2026-11-20", 20, 0), schedule("2026-11-20", possible), null, meta())
        assertEquals(PowerState.OUTAGE_SOON, result.state)
    }
}
