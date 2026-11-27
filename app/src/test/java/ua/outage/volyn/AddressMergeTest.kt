package ua.outage.volyn

import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.data.local.entities.DayScheduleEntity
import ua.outage.volyn.data.local.entities.OutageIntervalEntity
import ua.outage.volyn.data.remote.AddressFormState
import ua.outage.volyn.data.remote.OfficialSourceMetadata
import ua.outage.volyn.data.remote.RawFormResponse
import ua.outage.volyn.data.remote.RemoteFeedDataSource
import ua.outage.volyn.data.remote.SvitloFeedMapper
import ua.outage.volyn.data.repository.ScheduleRepositoryImpl
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.SourceStatus
import ua.outage.volyn.domain.repository.Clock
import ua.outage.volyn.domain.repository.ScheduleChangeNotifier

class AddressMergeTest {

    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val now = Instant.parse("2026-11-25T18:00:00Z")
    private val today = LocalDate.parse("2026-11-25")
    private val tomorrow = LocalDate.parse("2026-11-26")
    private val queueId = "volynoblenergo:2.2"
    private val profile = AddressProfile(
        city = "Луцьк",
        street = "Лесі Українки",
        house = "24",
        queueId = queueId,
        gpvQueueCode = "2.2",
        isExempt = false,
        verifiedAt = Instant.parse("2026-10-01T07:00:00Z"),
    )

    @Test
    fun `official form overrides only the selected queue`() = runBlocking {
        val form = FakeOfficialFormSource(
            mapOf(today to response(fixture("form_lutsk_lesi_today.html"))),
        )
        val (repo, fixtures) = repository(form)

        repo.sync()

        val stored = fixtures.schedules.getDay(queueId, today.toString())
        assertNotNull(stored)
        assertEquals("Офіційна форма", stored!!.sourceName)
        assertEquals(
            listOf(19 * 60 + 30 to 21 * 60 + 30),
            fixtures.schedules.getIntervals(queueId, today.toString()).map { it.startMin to it.endMin },
        )
        assertNull(fixtures.schedules.getDay("volynoblenergo:1.1", today.toString()))
    }

    @Test
    fun `parse error keeps proxy cache and marks parse error`() = runBlocking {
        val bad = RawFormResponse(
            html = "<table><tr><th>Wrong</th></tr></table>",
            availableDates = listOf(today, tomorrow),
            fetchedAt = now,
            state = AddressFormState.OK,
        )
        val (repo, fixtures) = repository(FakeOfficialFormSource(mapOf(today to bad)))

        repo.sync()

        val proxyDay = fixtures.schedules.getDay("volynoblenergo:1.1", "2026-11-20")
        assertNotNull(proxyDay)
        assertEquals(proxyDay, fixtures.schedules.getDay("volynoblenergo:1.1", "2026-11-20"))
        assertEquals(
            SourceStatus.PARSE_ERROR.name,
            fixtures.meta.current()!!.sourceStatus,
        )
    }

    @Test
    fun `unpublished tomorrow does not wipe a cached published day`() = runBlocking {
        val schedules = FakeScheduleDao()
        val tomorrowKey = DayScheduleEntity(
            day = tomorrow.toString(),
            queueId = queueId,
            status = DayStatus.PUBLISHED.name,
            sourceUpdatedAt = null,
            fetchedAt = now.toEpochMilliseconds(),
            sourceName = "svitlo-proxy",
            imageUrl = null,
            hash = "cached",
        )
        schedules.insertDay(tomorrowKey)
        schedules.insertIntervals(
            listOf(
                OutageIntervalEntity(
                    dayKey = tomorrow.toString(),
                    queueId = queueId,
                    startMin = 600,
                    endMin = 630,
                    kind = "PLANNED",
                ),
            ),
        )
        val form = FakeOfficialFormSource(
            mapOf(today to response(fixture("form_lutsk_lesi_today.html"))),
        )
        val (repo, fixtures) = repository(form, schedules)

        repo.sync()

        assertEquals(AddressFormState.NOT_PUBLISHED.name, fixtures.meta.current()!!.addressStatus)
        assertEquals("cached", fixtures.schedules.getDay(queueId, tomorrow.toString())!!.hash)
        assertEquals(1, fixtures.schedules.getIntervals(queueId, tomorrow.toString()).size)
    }

    @Test
    fun `both days empty keeps no-match state and cache`() = runBlocking {
        val (repo, fixtures) = repository(FakeOfficialFormSource())

        repo.sync()

        assertEquals(AddressFormState.NO_MATCH.name, fixtures.meta.current()!!.addressStatus)
        assertNotNull(fixtures.schedules.getDay("volynoblenergo:1.1", "2026-11-20"))
    }

    @Test
    fun `single notification after form change`() = runBlocking {
        val form = FakeOfficialFormSource()
        val (repo, fixtures) = repository(form)
        val settings = fixtures.settings

        repo.sync()
        assertNotNull(settings)
        fixtures.notifier.events.clear()

        // Move the last form fetch back so the cooldown does not suppress the check.
        settings.setFormFetch(
            Instant.fromEpochMilliseconds(now.toEpochMilliseconds() - 3_600_000L),
        )
        form.setResponses(mapOf(today to response(fixture("form_lutsk_lesi_today.html"))))
        repo.sync()

        assertEquals(1, fixtures.notifier.events.size)
        assertTrue(fixtures.notifier.events.first().first.name == "UPDATED" ||
            fixtures.notifier.events.first().first.name == "PUBLISHED")
    }

    private suspend fun repository(
        form: FakeOfficialFormSource,
        schedules: FakeScheduleDao = FakeScheduleDao(),
    ): Triple<ScheduleRepositoryImpl, Fixtures, FakeSettings> {
        val queues = FakeQueueDao()
        queues.upsertAll(
            listOf(
                ua.outage.volyn.data.local.entities.QueueEntity(
                    id = queueId,
                    operatorId = "volynoblenergo",
                    code = "2.2",
                    localityName = "Луцьк",
                ),
            ),
        )
        val meta = FakeSyncMetaDao()
        val notifier = FakeChangeNotifier()
        val settings = FakeSettings(queueId, profile)
        val repo = ScheduleRepositoryImpl(
            schedules,
            queues,
            meta,
            RemoteFeedDataSource(
                MutableOutageApi(validFeed()),
                json,
                SvitloFeedMapper(),
            ),
            FakeOfficialSource(null),
            form,
            object : Clock {
                override fun now(): Instant = now
                override fun kyivNow(): java.time.ZonedDateTime =
                    java.time.Instant.ofEpochMilli(now.toEpochMilliseconds())
                        .atZone(ua.outage.volyn.domain.time.ScheduleTime.KYIV_ZONE_ID)
            },
            settings,
            notifier,
        )
        return Triple(repo, Fixtures(schedules, meta, notifier, settings), settings)
    }

    private data class Fixtures(
        val schedules: FakeScheduleDao,
        val meta: FakeSyncMetaDao,
        val notifier: FakeChangeNotifier,
        val settings: FakeSettings,
    )

    private fun response(html: String) = RawFormResponse(
        html = html,
        availableDates = listOf(today, tomorrow),
        fetchedAt = now,
        state = AddressFormState.OK,
    )

    private fun fixture(name: String): String = requireNotNull(
        javaClass.classLoader.getResourceAsStream(name),
    ).bufferedReader().use { it.readText() }

    private fun validFeed(): String = javaClass.classLoader
        .getResourceAsStream("volyn_svitlo_snapshot.json")!!
        .bufferedReader().use { it.readText() }
}
