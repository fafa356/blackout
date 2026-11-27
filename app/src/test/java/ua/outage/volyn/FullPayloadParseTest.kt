package ua.outage.volyn

import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.data.remote.SvitloFeedDto
import ua.outage.volyn.data.remote.SvitloFeedMapper

class FullPayloadParseTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = false; explicitNulls = false }

    @Test
    fun `full live payload decodes and maps Volyn`() {
        val raw = javaClass.classLoader
            .getResourceAsStream("svitlo_full_payload.json")!!
            .bufferedReader().use { it.readText() }
        val dto = json.decodeFromString<SvitloFeedDto>(raw)
        val feed = SvitloFeedMapper().map(dto, Instant.parse("2026-11-20T19:00:00Z"))
        assertEquals(12, feed.queues.size)
        assertTrue(feed.schedules.isNotEmpty())
        val today51 = feed.schedules.first {
            it.day.toString() == "2026-11-20" && it.queueId.endsWith("5.1")
        }
        val tomorrow51 = feed.schedules.first {
            it.day.toString() == "2026-11-21" && it.queueId.endsWith("5.1")
        }
        assertTrue(today51.intervals.isNotEmpty())
        assertEquals(3, tomorrow51.intervals.size) // 03:30-07:00, 10:30-14:00, 17:30-21:00
        assertEquals(210, tomorrow51.intervals[0].startMinuteOfDay) // 03:30
        assertEquals(1260, tomorrow51.intervals[2].endMinuteOfDay)  // 21:00
    }
}
