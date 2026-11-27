package ua.outage.volyn

import kotlinx.coroutines.runBlocking
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.data.local.entities.DayScheduleEntity
import ua.outage.volyn.data.local.mappers.toDomain
import ua.outage.volyn.data.remote.OutageApi
import ua.outage.volyn.data.remote.RawFormResponse
import ua.outage.volyn.data.remote.RemoteFeedDataSource
import ua.outage.volyn.data.remote.AddressFormState
import ua.outage.volyn.data.remote.SvitloFeedMapper
import ua.outage.volyn.data.repository.ScheduleRepositoryImpl
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.domain.model.ScheduleSource
import ua.outage.volyn.domain.repository.Clock
import ua.outage.volyn.domain.time.ScheduleTime
import ua.outage.volyn.domain.usecase.FormatScheduleTextUseCase
import ua.outage.volyn.ui.home.AddressSheetState
import ua.outage.volyn.ui.home.AddressStep

class AddressSwitchingTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val now = Instant.parse("2026-11-25T18:00:00Z")
    private val today = LocalDate.parse("2026-11-25")
    private val queueId = "volynoblenergo:1.1"

    private val profile = AddressProfile(
        id = "home",
        label = "Дім",
        city = "Луцьк",
        street = "Лесі Українки",
        house = "61",
        queueId = queueId,
        gpvQueueCode = "1.1",
        isExempt = false,
        verifiedAt = Instant.parse("2026-10-01T07:00:00Z"),
    )

    private fun fixture(name: String): String = requireNotNull(
        javaClass.classLoader.getResourceAsStream(name),
    ).bufferedReader().use { it.readText() }

    private fun feedForToday(): String = requireNotNull(
        javaClass.classLoader.getResourceAsStream("volyn_svitlo_snapshot.json"),
    ).bufferedReader().use { it.readText() }.replace("2026-11-20", "2026-11-25")

    private fun response(html: String) = RawFormResponse(
        html = html,
        availableDates = listOf(today, LocalDate.parse("2026-11-26")),
        fetchedAt = now,
        state = AddressFormState.OK,
    )

    private suspend fun repository(
        form: FakeOfficialFormSource,
    ): Triple<ScheduleRepositoryImpl, FakeScheduleDao, FakeSettings> {
        val schedules = FakeScheduleDao()
        val queues = FakeQueueDao().apply {
            upsertAll(
                listOf(
                    ua.outage.volyn.data.local.entities.QueueEntity(
                        id = queueId,
                        operatorId = "volynoblenergo",
                        code = "1.1",
                        localityName = "Луцьк",
                    ),
                ),
            )
        }
        val settings = FakeSettings(queueId, profile)
        val repo = ScheduleRepositoryImpl(
            schedules,
            queues,
            FakeSyncMetaDao(),
            RemoteFeedDataSource(
                object : OutageApi {
                    override suspend fun fetchRawFeed(): String = feedForToday()
                },
                json,
                SvitloFeedMapper(),
            ),
            FakeOfficialSource(null),
            form,
            object : Clock {
                override fun now(): Instant = now
                override fun kyivNow(): java.time.ZonedDateTime =
                    java.time.Instant.ofEpochMilli(now.toEpochMilliseconds())
                        .atZone(ScheduleTime.KYIV_ZONE_ID)
            },
            settings,
            FakeChangeNotifier(),
        )
        return Triple(repo, schedules, settings)
    }

    @Test
    fun `proxy never overwrites a form sourced day`() = runBlocking {
        val form = FakeOfficialFormSource(mapOf(today to response(fixture("form_lutsk_lesi_today.html"))))
        val (repo, schedules) = repository(form)

        repo.sync()
        val stored = schedules.getDay(queueId, today.toString())!!
        assertEquals("FORM", stored.source)
        assertEquals(480, schedules.getIntervals(queueId, today.toString()).first().startMin)

        // Second cycle: the form is behind its 30-minute gate, proxy still loads.
        repo.sync()
        assertEquals("FORM", schedules.getDay(queueId, today.toString())!!.source)
        assertEquals(1, schedules.getIntervals(queueId, today.toString()).size)
    }

    @Test
    fun `force form bypasses the cooldown on address switch`() = runBlocking {
        val form = FakeOfficialFormSource(mapOf(today to response(fixture("form_lutsk_lesi_today.html"))))
        val (repo, _, settings) = repository(form)
        settings.setFormFetch(now)

        repo.sync()
        assertEquals(0, form.calls.size)

        repo.sync(forceForm = true)
        assertEquals(2, form.calls.size)
    }

    @Test
    fun `official marker change alone does not trigger a fetch`() = runBlocking {
        val form = FakeOfficialFormSource()
        val (repo, _, settings) = repository(form)
        settings.setFormFetch(now)

        repo.sync()

        assertTrue(form.calls.isEmpty())
    }

    @Test
    fun `legacy day source falls back to proxy`() {
        val entity = DayScheduleEntity(
            day = "2026-11-25",
            queueId = queueId,
            status = "PUBLISHED",
            sourceUpdatedAt = null,
            fetchedAt = now.toEpochMilliseconds(),
            sourceName = "test",
            imageUrl = null,
            hash = "hash",
        )
        assertEquals(ScheduleSource.PROXY, entity.toDomain(emptyList()).source)
    }

    @Test
    fun `new copy is laconic and uses no forbidden words`() {
        val format = FormatScheduleTextUseCase()
        val strings = listOf(
            format.todayTitle(180),
            format.todayTitle(0),
            format.tomorrowTitle(210),
            format.noMoreToday(),
            format.pastHeader(2),
            format.activeStatus(),
            format.until(1290),
            format.addressesTitle(),
            format.addressAdd(),
            format.addressNameHint(),
            format.addressSave(),
            format.addressDelete(),
            format.manualQueue(),
            format.streetLine(profile),
        )
        strings.forEach { text ->
            assertFalse("ДАЛІ in $text", text.contains("ДАЛІ"))
            assertFalse("минуло in $text", text.contains("минуло", ignoreCase = true))
            assertFalse("ЗАРАЗ in $text", text.contains("ЗАРАЗ"))
            assertFalse("Київ in $text", text.contains("Київ"))
            assertTrue(text.isNotBlank())
        }
        assertEquals("до 21:30", format.until(1290))
        assertEquals("Було сьогодні (2)", format.pastHeader(2))
    }

    @Test
    fun `editing an address name keeps its queue`() {
        val state = AddressSheetState.forEdit(profile)

        assertEquals(AddressStep.NAME, state.step)
        assertEquals("home", state.editId)
        assertEquals("Дім", state.label)
        assertEquals(queueId, state.manualQueueId)
        assertFalse(state.noMatch)
    }

    @Test
    fun `editing an exempt address does not invent a queue`() {
        val exempt = profile.copy(queueId = null, gpvQueueCode = null, isExempt = true)
        val state = AddressSheetState.forEdit(exempt)

        assertEquals(null, state.manualQueueId)
        assertFalse(state.noMatch)
    }

    @Test
    fun `day titles carry the total and the empty state`() {
        val format = FormatScheduleTextUseCase()
        assertEquals("Сьогодні · 3 год без світла", format.todayTitle(180))
        assertEquals("Сьогодні · без відключень", format.todayTitle(0))
        assertEquals("Завтра · 7 год без світла", format.tomorrowTitle(420))
        assertEquals("На сьогодні відключень більше немає", format.noMoreToday())
    }
}
