package ua.outage.volyn

import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.data.remote.FeedParseException
import ua.outage.volyn.data.remote.SvitloFeedDto
import ua.outage.volyn.data.remote.SvitloFeedMapper
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.OperatorId

class SvitloFeedMapperTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val mapper = SvitloFeedMapper()
    private val fetched = Instant.parse("2026-11-20T19:00:00Z")

    private fun realSnapshot(): SvitloFeedDto = json.decodeFromString<SvitloFeedDto>(
        javaClass.classLoader.getResourceAsStream("volyn_svitlo_snapshot.json")!!
            .bufferedReader().use { it.readText() },
    )

    @Test
    fun `real payload extracts Volyn queues with composite ids`() {
        val feed = mapper.map(realSnapshot(), fetched)
        assertEquals(2, feed.queues.size)
        assertTrue(feed.queues.all { it.operator == OperatorId.VOLYNOBLENERGO })
        assertEquals("volynoblenergo:1.1", feed.queues.first().id)
        assertEquals("Волинська область · Черга 1.1", feed.queues.first().header)
    }

    @Test
    fun `real payload merges 30-minute off slots into intervals`() {
        val feed = mapper.map(realSnapshot(), fetched)
        val today = feed.schedules.first { it.day.toString() == "2026-11-20" && it.queueId.endsWith("1.1") }
        assertEquals(DayStatus.PUBLISHED, today.status)
        assertEquals(2, today.intervals.size)
        assertEquals(630, today.intervals[0].startMinuteOfDay) // 10:30
        assertEquals(810, today.intervals[0].endMinuteOfDay)   // 13:30
        assertEquals(1020, today.intervals[1].startMinuteOfDay) // 17:00
        assertEquals(1230, today.intervals[1].endMinuteOfDay)   // 20:30
    }

    @Test
    fun `real payload includes tomorrow schedule ending at 24h`() {
        val feed = mapper.map(realSnapshot(), fetched)
        val tomorrow = feed.schedules.first { it.day.toString() == "2026-11-21" && it.queueId.endsWith("1.1") }
        assertEquals(1440, tomorrow.intervals.last().endMinuteOfDay)
    }

    @Test
    fun `23_30 off slot produces 24_00 end`() {
        val intervals = mapper.mergeOutages(mapOf("23:30" to 2, "23:00" to 1))
        assertEquals(1, intervals.size)
        assertEquals(1410, intervals.first().startMinuteOfDay)
        assertEquals(1440, intervals.first().endMinuteOfDay)
    }

    @Test
    fun `power-on slots are ignored`() {
        assertTrue(mapper.mergeOutages(mapOf("00:00" to 1, "00:30" to 1)).isEmpty())
    }

    @Test
    fun `missing tomorrow means no tomorrow schedule`() {
        val dto = realSnapshot().copy(date_tomorrow = null)
        val feed = mapper.map(dto, fetched)
        assertTrue(feed.schedules.none { it.day.toString() == "2026-11-21" })
    }

    @Test(expected = FeedParseException::class)
    fun `missing date_today is rejected`() {
        mapper.map(realSnapshot().copy(date_today = ""), fetched)
    }

    @Test(expected = FeedParseException::class)
    fun `payload without Volyn region is rejected`() {
        mapper.map(realSnapshot().copy(regions = emptyList()), fetched)
    }
}
