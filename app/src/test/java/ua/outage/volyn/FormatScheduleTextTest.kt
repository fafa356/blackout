package ua.outage.volyn

import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Test
import ua.outage.volyn.domain.model.OperatorId
import ua.outage.volyn.domain.model.OutageInterval
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.time.ScheduleTime
import ua.outage.volyn.domain.usecase.FormatScheduleTextUseCase

class FormatScheduleTextTest {
    private val format = FormatScheduleTextUseCase()

    @Test
    fun `time formatting handles midnight boundary`() {
        assertEquals("00:00", ScheduleTime.formatMinute(0))
        assertEquals("20:30", ScheduleTime.formatMinute(1230))
        assertEquals("23:59", ScheduleTime.formatMinute(1439))
        assertEquals("24:00", ScheduleTime.formatMinute(1440))
    }

    @Test
    fun `duration uses full Ukrainian words`() {
        assertEquals("3 год 30 хв", ScheduleTime.formatDuration(210))
        assertEquals("4 год", ScheduleTime.formatDuration(240))
        assertEquals("30 хв", ScheduleTime.formatDuration(30))
        assertEquals("0 хв", ScheduleTime.formatDuration(0))
    }

    @Test
    fun `interval row is one clear time range`() {
        assertEquals("20:30–24:00", format.timeRange(OutageInterval(1230, 1440)))
        assertEquals("00:00–00:30", format.timeRange(OutageInterval(0, 30)))
    }

    @Test
    fun `upcoming rows drop past intervals and mark only the active one`() {
        val intervals = listOf(
            OutageInterval(480, 660),
            OutageInterval(1050, 1230),
            OutageInterval(1350, 1440),
        )
        val now = 1115
        val upcoming = intervals.filter { it.endMinuteOfDay > now }

        assertEquals(2, upcoming.size)
        assertEquals(listOf(1050, 1350), upcoming.map { it.startMinuteOfDay })
        assertEquals(1, upcoming.count { it.contains(now) })
        assertEquals(1440, upcoming.maxOf { it.endMinuteOfDay })
    }

    @Test
    fun `day end line names the last outage end without an axis`() {
        assertEquals("Після 20:30 — без відключень", format.dayEndsClear(1230))
        assertEquals("Після 24:00 — без відключень", format.dayEndsClear(1440))
        assertEquals("Після 00:00 — без відключень", format.dayEndsClear(0))
    }

    @Test
    fun `day row labels stay short and use no forbidden words`() {
        val text = listOf(
            format.dayEndsClear(1230),
            format.activeStatus(),
            format.noMoreToday(),
            format.timeRange(OutageInterval(480, 660)),
        )
        text.forEach {
            org.junit.Assert.assertFalse(it.contains("ДАЛІ"))
            org.junit.Assert.assertFalse(it.contains("ЗАРАЗ"))
            org.junit.Assert.assertFalse(it.contains("минуло", ignoreCase = true))
            org.junit.Assert.assertTrue(it.length <= 40)
        }
    }

    @Test
    fun `header contains locality and queue`() {
        val queue = Queue("volynoblenergo:1.1", OperatorId.VOLYNOBLENERGO, "1.1", "Луцьк")
        assertEquals("Луцьк · Черга 1.1", format.header(queue))
    }

    @Test
    fun `last updated and totals are readable`() {
        assertEquals("Оновлено 18:05", format.lastUpdated(Instant.parse("2026-11-20T16:05:00Z")))
        assertEquals(
            "Офіційний графік оновився, але джерело ще показує старі дані. Перевірте пізніше.",
            format.staleUpstreamNote(),
        )
        assertEquals("Усього без світла: 7 год 30 хв", format.totalDark(450))
        assertEquals("Графік на 21.11 ще не опубліковано", format.notPublished("21.11"))
        assertEquals("21.11 без світла: 9 год 30 хв", format.dayTotalDark("21.11", 570))
        assertEquals("00:09", format.countdown(9))
        assertEquals("01:47", format.countdown(107))
        assertEquals(
            "Дані від 17:58 — можуть бути застарілими",
            format.staleNote(Instant.parse("2026-11-20T15:58:00Z")),
        )
    }
}
