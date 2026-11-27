package ua.outage.volyn

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.data.remote.AddressFormState
import ua.outage.volyn.data.remote.OfficialFormParser
import ua.outage.volyn.domain.model.IntervalKind
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.model.OperatorId
import ua.outage.volyn.domain.time.ScheduleTime

class OfficialFormParserTest {

    private val fetchedAt = Instant.parse("2026-11-25T18:05:00Z")

    @Test
    fun `date options are read from the form page`() {
        val dates = OfficialFormParser.parseAvailableDates(fixture("form_page.html"))
        assertEquals(
            listOf(LocalDate.parse("2026-11-25"), LocalDate.parse("2026-11-26")),
            dates,
        )
    }

    @Test
    fun `real today fixture is parsed into two queues`() {
        val result = OfficialFormParser.parseSchedule(fixture("form_lutsk_lesi_today.html"), fetchedAt)

        assertEquals(AddressFormState.OK, result.state)
        assertEquals(2, result.results.size)
        val byQueue = result.results.associateBy { it.queueId }
        val q22 = byQueue.getValue(Queue.buildId(OperatorId.VOLYNOBLENERGO, "2.2"))
        assertEquals(1, q22.intervals.size)
        assertEquals(19 * 60 + 30, q22.intervals.first().startMinuteOfDay)
        assertEquals(21 * 60 + 30, q22.intervals.first().endMinuteOfDay)
        assertEquals(IntervalKind.PLANNED, q22.intervals.first().kind)
        assertTrue(q22.houses.contains("24A"))
        val q11 = byQueue.getValue(Queue.buildId(OperatorId.VOLYNOBLENERGO, "1.1"))
        assertEquals(8 * 60, q11.intervals.first().startMinuteOfDay)
        assertEquals(11 * 60, q11.intervals.first().endMinuteOfDay)
    }

    @Test
    fun `updated marker is parsed in Kyiv time`() {
        val result = OfficialFormParser.parseSchedule(fixture("form_lutsk_lesi_today.html"), fetchedAt)
        val marker = requireNotNull(result.marker)
        assertEquals(20 * 60, ScheduleTime.minuteOfDay(marker))
        assertEquals(fetchedAt, result.results.first().fetchedAt)
    }

    @Test
    fun `empty tomorrow is a raw no-match`() {
        val result = OfficialFormParser.parseSchedule(fixture("form_lutsk_lesi_tomorrow.html"), fetchedAt)
        assertEquals(AddressFormState.NO_MATCH, result.state)
        assertTrue(result.results.isEmpty())
    }

    @Test
    fun `not found fixture is a no-match`() {
        val result = OfficialFormParser.parseSchedule(fixture("form_not_found.html"), fetchedAt)
        assertEquals(AddressFormState.NO_MATCH, result.state)
        assertNotNull(result.marker) // marker is informational, not a fetch gate
        assertTrue(result.results.isEmpty())
    }

    @Test
    fun `changed table header is a parse error`() {
        val html = """<table><tr><th>Район</th><th>Місто</th></tr>
            <tr><td>Луцький</td><td>Луцьк</td></tr></table>"""
        val result = OfficialFormParser.parseSchedule(html, fetchedAt)
        assertEquals(AddressFormState.PARSE_ERROR, result.state)
        assertTrue(result.results.isEmpty())
    }

    @Test
    fun `24 00 becomes 1440`() {
        val html = tableWithRow("23:00-24:00")
        val result = OfficialFormParser.parseSchedule(html, fetchedAt)
        assertEquals(AddressFormState.OK, result.state)
        val interval = result.results.first().intervals.first()
        assertEquals(23 * 60, interval.startMinuteOfDay)
        assertEquals(1440, interval.endMinuteOfDay)
    }

    @Test
    fun `duplicate intervals are collapsed`() {
        val html = """<table>
            <tr><th>Район</th><th>Нас. пункт</th><th>Вулиця</th><th>Будинок</th>
            <th>Черга</th><th>Дата відключення</th><th>Години відключення</th></tr>
            <tr><td>Луцький</td><td>Луцьк</td><td>Лесі Українки</td><td>1</td>
            <td>2.2</td><td>2026-11-25</td><td>19:30-21:30</td></tr>
            <tr><td>Луцький</td><td>Луцьк</td><td>Лесі Українки</td><td>2</td>
            <td>2.2</td><td>2026-11-25</td><td>19:30-21:30</td></tr>
            </table>"""
        val result = OfficialFormParser.parseSchedule(html, fetchedAt)
        assertEquals(1, result.results.size)
        assertEquals(setOf("1", "2"), result.results.first().houses)
    }

    @Test
    fun `address queue fixture maps houses and exempt addresses`() {
        val result = OfficialFormParser.parseAddressQueues(fixture("form_cherga_lutsk.html"))
        assertEquals(AddressFormState.OK, result.state)
        assertTrue(result.rows.isNotEmpty())
        val exempt = result.rows.first { it.queueId == null }
        assertTrue(exempt.gavQueue.equals("Не залучено", ignoreCase = true))
        val enrolled = result.rows.first { it.queueId != null }
        assertEquals(
            Queue.buildId(OperatorId.VOLYNOBLENERGO, "2.2"),
            enrolled.queueId,
        )
    }

    private fun tableWithRow(hours: String) = """<table>
        <tr><th>Район</th><th>Нас. пункт</th><th>Вулиця</th><th>Будинок</th>
        <th>Черга</th><th>Дата відключення</th><th>Години відключення</th></tr>
        <tr><td>Луцький</td><td>Луцьк</td><td>Лесі Українки</td><td>1</td>
        <td>1.1</td><td>2026-11-25</td><td>$hours</td></tr>
        </table>"""

    private fun fixture(name: String): String = requireNotNull(
        javaClass.classLoader.getResourceAsStream(name),
    ).bufferedReader().use { it.readText() }
}
