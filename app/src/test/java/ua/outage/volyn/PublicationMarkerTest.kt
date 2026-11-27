package ua.outage.volyn

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.ScheduleSource
import ua.outage.volyn.domain.usecase.publicationMarker

class PublicationMarkerTest {
    private val fetched = Instant.parse("2026-11-25T20:56:00Z")
    private val proxyMarker = Instant.parse("2026-11-25T19:09:00Z") // 21:09 Kyiv, older API marker
    private val formMarker = Instant.parse("2026-11-25T20:00:00Z") // 22:00 Kyiv, site's "Оновлено"

    private fun day(source: ScheduleSource, marker: Instant?) = DaySchedule(
        day = LocalDate.parse("2026-11-25"),
        queueId = "volynoblenergo:5.1",
        status = DayStatus.PUBLISHED,
        sourceUpdatedAt = marker,
        fetchedAt = fetched,
        sourceName = "test",
        imageUrl = null,
        intervals = emptyList(),
        source = source,
    )

    @Test
    fun `form marker wins even when today came from the proxy`() {
        val today = day(ScheduleSource.PROXY, proxyMarker)
        val tomorrow = day(ScheduleSource.FORM, formMarker)

        assertEquals(formMarker, publicationMarker(today, tomorrow))
    }

    @Test
    fun `form marker wins when today is form sourced`() {
        val today = day(ScheduleSource.FORM, formMarker)
        val tomorrow = day(ScheduleSource.PROXY, proxyMarker)

        assertEquals(formMarker, publicationMarker(today, tomorrow))
    }

    @Test
    fun `without a form day the proxy marker is used`() {
        assertEquals(
            proxyMarker,
            publicationMarker(day(ScheduleSource.PROXY, proxyMarker), day(ScheduleSource.PROXY, null)),
        )
    }

    @Test
    fun `a form day without marker falls back and empty days show nothing`() {
        assertEquals(
            proxyMarker,
            publicationMarker(day(ScheduleSource.FORM, null), day(ScheduleSource.PROXY, proxyMarker)),
        )
        assertNull(publicationMarker(null, null))
    }
}
