package ua.outage.volyn

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.domain.alerts.AlertPlanner
import ua.outage.volyn.domain.alerts.AlertType
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.OperatorId
import ua.outage.volyn.domain.model.OutageInterval
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.time.ScheduleTime
import java.time.ZonedDateTime

class AlertPlannerTest {
    private val planner = AlertPlanner()
    private val queue = Queue("volynoblenergo:1.1", OperatorId.VOLYNOBLENERGO, "1.1", "Луцьк")
    private val fetched = Instant.parse("2026-11-20T15:00:00Z")
    private val evening = OutageInterval(1230, 1440) // 20:30 – 24:00

    private fun at(day: String, hour: Int, minute: Int = 0): ZonedDateTime =
        java.time.LocalDate.parse(day).atTime(hour, minute).atZone(ScheduleTime.KYIV_ZONE_ID)

    private fun epoch(day: String, hour: Int, minute: Int = 0): Long =
        at(day, hour, minute).toInstant().toEpochMilli()

    private fun schedule(day: String, vararg intervals: OutageInterval) = DaySchedule(
        day = LocalDate.parse(day),
        queueId = queue.id,
        status = DayStatus.PUBLISHED,
        sourceUpdatedAt = fetched,
        fetchedAt = fetched,
        sourceName = "test",
        imageUrl = null,
        intervals = intervals.toList(),
    )

    @Test
    fun `pre-outage alarm fires leadMinutes before interval start`() {
        val result = planner.plan(queue, schedule("2026-11-20", evening), null, at("2026-11-20", 19, 50), 30, true)
        val pre = result.first { it.type == AlertType.PRE_OUTAGE }
        assertEquals(epoch("2026-11-20", 20, 0), pre.triggerAtMillis)
        assertEquals("Відключення через 30 хв", pre.title)
        assertEquals("Луцьк · Черга 1.1 · з 20:30 до 24:00", pre.message)
    }

    @Test
    fun `power-back alarm fires at interval end including 24h`() {
        val result = planner.plan(queue, schedule("2026-11-20", evening), null, at("2026-11-20", 19, 50), 30, true)
        val back = result.first { it.type == AlertType.POWER_BACK }
        assertEquals(epoch("2026-11-21", 0, 0), back.triggerAtMillis)
        assertEquals("Світло має повернутися", back.title)
    }

    @Test
    fun `past pre-outage is skipped but future power-back remains`() {
        val result = planner.plan(queue, schedule("2026-11-20", evening), null, at("2026-11-20", 22, 0), 30, true)
        assertTrue(result.none { it.type == AlertType.PRE_OUTAGE })
        assertEquals(1, result.size)
        assertEquals(AlertType.POWER_BACK, result.first().type)
    }

    @Test
    fun `tomorrow interval crossing midnight gets correct triggers`() {
        val early = OutageInterval(60, 180) // 01:00 – 03:00
        val result = planner.plan(
            queue, null, schedule("2026-11-21", early), at("2026-11-20", 23, 0), 30, true,
        )
        val pre = result.first { it.type == AlertType.PRE_OUTAGE }
        val back = result.first { it.type == AlertType.POWER_BACK }
        assertEquals(epoch("2026-11-21", 0, 30), pre.triggerAtMillis)
        assertEquals(epoch("2026-11-21", 3, 0), back.triggerAtMillis)
    }

    @Test
    fun `disabled notifications produce no alarms`() {
        val result = planner.plan(queue, schedule("2026-11-20", evening), null, at("2026-11-20", 19, 50), 30, false)
        assertTrue(result.isEmpty())
    }

    @Test
    fun `request ids are deterministic so alarms are replaced not duplicated`() {
        val first = planner.plan(queue, schedule("2026-11-20", evening), null, at("2026-11-20", 19, 50), 30, true)
        val second = planner.plan(queue, schedule("2026-11-20", evening), null, at("2026-11-20", 19, 50), 30, true)
        assertEquals(first.map { it.requestId }, second.map { it.requestId })
        assertEquals(first.size, first.map { it.requestId }.toSet().size)
    }

    @Test
    fun `outdated alarm id disappears from the new plan`() {
        val before = planner.plan(queue, schedule("2026-11-20", evening), null, at("2026-11-20", 19, 50), 30, true)
        val oldPreId = before.first { it.type == AlertType.PRE_OUTAGE }.requestId
        val after = planner.plan(queue, schedule("2026-11-20", evening), null, at("2026-11-20", 21, 0), 30, true)
        assertFalse(after.any { it.requestId == oldPreId })
    }

    @Test
    fun `no schedule means no alarms and no data loss`() {
        val result = planner.plan(queue, null, null, at("2026-11-20", 19, 50), 30, true)
        assertTrue(result.isEmpty())
    }
}
