package ua.outage.volyn

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.HomeUiState
import ua.outage.volyn.domain.model.OperatorId
import ua.outage.volyn.domain.model.OutageInterval
import ua.outage.volyn.domain.model.PowerState
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.model.SourceStatus
import ua.outage.volyn.domain.usecase.FormatScheduleTextUseCase
import ua.outage.volyn.widget.WidgetStateMapper

class WidgetStateMapperTest {
    private val mapper = WidgetStateMapper(FormatScheduleTextUseCase())
    private val queue = Queue("volynoblenergo:1.1", OperatorId.VOLYNOBLENERGO, "1.1", "Луцьк")
    private val fetched = Instant.parse("2026-11-20T16:05:00Z")
    private val evening = OutageInterval(1230, 1440)

    private fun day(
        day: String = "2026-11-20",
        status: DayStatus = DayStatus.PUBLISHED,
        vararg intervals: OutageInterval,
    ) = DaySchedule(
        day = LocalDate.parse(day),
        queueId = queue.id,
        status = status,
        sourceUpdatedAt = fetched,
        fetchedAt = fetched,
        sourceName = "test",
        imageUrl = null,
        intervals = intervals.toList(),
    )

    private fun home(
        state: PowerState = PowerState.POWER_ON,
        withQueue: Boolean = true,
        today: DaySchedule? = day("2026-11-20", DayStatus.PUBLISHED, evening),
        tomorrow: DaySchedule? = null,
        staleNote: String? = null,
        sourceError: SourceStatus? = null,
    ) = HomeUiState(
        queue = queue.takeIf { withQueue },
        header = if (withQueue) queue.header else "Оберіть місто і чергу",
        state = state,
        countdown = "00:23",
        countdownCaption = "Відключення через",
        today = today,
        tomorrow = tomorrow,
        todayDay = LocalDate.parse("2026-11-20"),
        tomorrowDay = LocalDate.parse("2026-11-21"),
        totalDarkLabel = null,
        tomorrowTotalDarkLabel = "21.11 без світла: 9 год 30 хв",
        lastUpdatedLabel = "Оновлено 18:05",
        isStale = staleNote != null,
        sourceError = sourceError,
        emergencyNote = null,
        nowMinute = 1115,
        staleNote = staleNote,
        scheduleUpdatedLabel = "Оновлено 18:05 · графік від 20:08",
        staleUpstreamNote = null,
    )

    @Test
    fun `compact detail is a single today line`() {
        val state = mapper.map(home())
        assertEquals("Сьогодні 20:30–24:00", state.compactDetail)
        assertEquals("СВІТЛО Є", state.statusLabel)
        assertEquals("00:23", state.countdown)
        assertNull(state.note)
    }

    @Test
    fun `medium content includes today tomorrow and freshness`() {
        val state = mapper.map(home())
        assertEquals("Сьогодні 20:30–24:00", state.todayLabel)
        assertEquals("Графік на 21.11 ще не опубліковано", state.tomorrowLabel)
        assertEquals("Оновлено 18:05 · графік від 20:08", state.lastUpdated)
        assertEquals("21.11 без світла: 9 год 30 хв", state.tomorrowTotalLabel)
    }

    @Test
    fun `stale and offline labels are explicit`() {
        val stale = mapper.map(home(staleNote = "Дані від 17:58 — можуть бути застарілими"))
        assertEquals("Дані від 17:58 — можуть бути застарілими", stale.note)
        assertEquals(stale.note, stale.compactDetail)

        val offline = mapper.map(home(sourceError = SourceStatus.TIMEOUT))
        assertEquals("Немає зв'язку з джерелом", offline.note)
    }

    @Test
    fun `missing queue falls back to onboarding deep link`() {
        val state = mapper.map(home(withQueue = false, today = null, state = PowerState.NO_DATA))
        assertEquals("Оберіть місто і чергу", state.header)
        assertEquals("outage://queue/", state.deepLink)
        assertEquals("ДАНІ ВІДСУТНІ", state.statusLabel)
    }

    @Test
    fun `deep link encodes queue id and highlights upcoming interval`() {
        val state = mapper.map(home())
        assertEquals("outage://queue/volynoblenergo%3A1.1?highlightStart=1230", state.deepLink)
        assertEquals(
            "outage://queue/volynoblenergo%3A1.1",
            WidgetStateMapper.deepLink("volynoblenergo:1.1"),
        )
    }

    @Test
    fun `tomorrow schedule replaces unpublished label`() {
        val state = mapper.map(home(tomorrow = day("2026-11-21", DayStatus.PUBLISHED, OutageInterval(60, 180))))
        assertEquals("21.11 01:00–03:00", state.tomorrowLabel)
        assertTrue(state.todayLabel!!.startsWith("Сьогодні"))
    }

    @Test
    fun `after last outage compact widget points to tomorrow`() {
        val pastToday = home().copy(nowMinute = 1440)
        val withTomorrow = pastToday.copy(
            tomorrow = day("2026-11-21", DayStatus.PUBLISHED, OutageInterval(210, 420)),
        )
        val state = mapper.map(withTomorrow)
        assertEquals("21.11 03:30–07:00", state.compactDetail)
        assertEquals("Сьогодні більше не відключать", state.todayLabel)
    }

    @Test
    fun `emergency keeps warning glyph and no countdown claim`() {
        val state = mapper.map(home(state = PowerState.EMERGENCY))
        assertEquals("⚠", state.statusIcon)
        assertEquals("АВАРІЙНЕ ВІДКЛЮЧЕННЯ", state.statusLabel)
    }
}
