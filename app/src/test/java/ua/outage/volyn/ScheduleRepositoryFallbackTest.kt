package ua.outage.volyn

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.data.local.dao.QueueDao
import ua.outage.volyn.data.local.dao.ScheduleDao
import ua.outage.volyn.data.local.dao.SyncMetaDao
import ua.outage.volyn.data.local.entities.DayScheduleEntity
import ua.outage.volyn.data.local.entities.OperatorEntity
import ua.outage.volyn.data.local.entities.OutageIntervalEntity
import ua.outage.volyn.data.local.entities.QueueEntity
import ua.outage.volyn.data.local.entities.SyncMetaEntity
import ua.outage.volyn.data.remote.OfficialOptionsDataSource
import ua.outage.volyn.data.remote.OfficialSourceMetadata
import ua.outage.volyn.data.remote.OutageApi
import ua.outage.volyn.data.remote.RemoteFeedDataSource
import ua.outage.volyn.data.remote.SvitloFeedMapper
import ua.outage.volyn.data.repository.ScheduleRepositoryImpl
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.model.SourceStatus
import ua.outage.volyn.domain.repository.ScheduleChangeKind
import ua.outage.volyn.domain.repository.ScheduleChangeNotifier
import ua.outage.volyn.domain.repository.Clock
import ua.outage.volyn.domain.repository.SettingsRepository
import ua.outage.volyn.domain.repository.SyncOutcome
import java.io.IOException
import java.time.ZonedDateTime

class ScheduleRepositoryFallbackTest {
    private val now = Instant.parse("2026-11-20T16:00:00Z")
    private val oldFetch = Instant.parse("2026-11-20T15:00:00Z").toEpochMilliseconds()
    private val queueId = "volynoblenergo:1.1"
    private val day = "2026-11-20"
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private val validFeed: String
        get() = javaClass.classLoader
            .getResourceAsStream("volyn_svitlo_snapshot.json")!!
            .bufferedReader()
            .use { it.readText() }

    private fun cachedDay() = DayScheduleEntity(
        day = day,
        queueId = queueId,
        status = "published",
        sourceUpdatedAt = oldFetch,
        fetchedAt = oldFetch,
        sourceName = "test",
        imageUrl = null,
        hash = "old-hash",
    )

    private fun cachedInterval() = OutageIntervalEntity(
        dayKey = day, queueId = queueId, startMin = 1230, endMin = 1440, kind = "PLANNED",
    )

    private suspend fun seedCache(scheduleDao: ScheduleDao, syncMetaDao: SyncMetaDao) {
        scheduleDao.insertDay(cachedDay())
        scheduleDao.insertIntervals(listOf(cachedInterval()))
        syncMetaDao.upsert(
            SyncMetaEntity(
                lastFetchedAt = oldFetch,
                lastSuccessfulAt = oldFetch,
                sourceStatus = SourceStatus.OK.name,
                consecutiveFailures = 0,
                schemaVersion = 1,
            )
        )
    }

    private suspend fun repository(
        api: OutageApi,
        official: OfficialOptionsDataSource = FakeOfficialSource(null),
    ): Pair<ScheduleRepositoryImpl, Fixtures> {
        val schedules = FakeScheduleDao()
        val queues = FakeQueueDao()
        val meta = FakeSyncMetaDao()
        seedCache(schedules, meta)
        val notifier = FakeChangeNotifier()
        val repo = ScheduleRepositoryImpl(
            schedules, queues, meta,
            RemoteFeedDataSource(api, json, SvitloFeedMapper()),
            official, FakeOfficialFormSource(), FixedClock(now), FakeSettings(queueId), notifier,
        )
        return repo to Fixtures(schedules, meta, notifier)
    }

    private data class Fixtures(
        val schedules: FakeScheduleDao,
        val meta: FakeSyncMetaDao,
        val notifier: FakeChangeNotifier,
    )

    @Test
    fun `network failure keeps cached schedule and records timeout`() = runBlocking {
        val api = object : OutageApi {
            override suspend fun fetchRawFeed(): String = throw IOException("offline")
        }
        val (repo, fixtures) = repository(api)

        val result = repo.sync()

        assertTrue(result.isFailure)
        assertEquals(SourceStatus.TIMEOUT.name, fixtures.meta.current()!!.sourceStatus)
        assertEquals(1, fixtures.meta.current()!!.consecutiveFailures)
        assertEquals(oldFetch, fixtures.meta.current()!!.lastSuccessfulAt)
        assertEquals(oldFetch, fixtures.schedules.getDay(queueId, day)!!.fetchedAt)
        assertEquals(1, fixtures.schedules.intervalsSnapshot().size)
    }

    @Test
    fun `malformed payload keeps cached schedule and records parse error`() = runBlocking {
        val api = object : OutageApi {
            override suspend fun fetchRawFeed(): String = "{ broken json"
        }
        val (repo, fixtures) = repository(api)

        val result = repo.sync()

        assertTrue(result.isFailure)
        assertEquals(SourceStatus.PARSE_ERROR.name, fixtures.meta.current()!!.sourceStatus)
        assertEquals(oldFetch, fixtures.schedules.getDay(queueId, day)!!.fetchedAt)
        assertEquals(1, fixtures.schedules.intervalsSnapshot().size)
    }

    @Test
    fun `valid payload replaces cache and records success`() = runBlocking {
        val api = object : OutageApi {
            override suspend fun fetchRawFeed(): String = validFeed
        }
        val (repo, fixtures) = repository(api)

        val result = repo.sync()

        assertTrue(result.isSuccess)
        assertEquals(SyncOutcome.UPDATED, result.getOrThrow())
        assertEquals(SourceStatus.OK.name, fixtures.meta.current()!!.sourceStatus)
        assertEquals(0, fixtures.meta.current()!!.consecutiveFailures)
        val updated = fixtures.schedules.getDay(queueId, day)
        assertNotNull(updated)
        assertEquals(now.toEpochMilliseconds(), updated!!.fetchedAt)
        assertEquals(630, fixtures.schedules.intervalsSnapshot().first().startMin)
    }

    @Test
    fun `identical payload does not rewrite cached days`() = runBlocking {
        val (repo, fixtures) = repository(MutableOutageApi(validFeed))

        repo.sync()
        val afterFirst = fixtures.schedules.replaceCount
        repo.sync()

        assertTrue("first sync must write something", afterFirst > 0)
        assertEquals(afterFirst, fixtures.schedules.replaceCount)
    }

    @Test
    fun `changed schedule produces change notification`() = runBlocking {
        val api = MutableOutageApi(validFeed)
        val (repo, fixtures) = repository(api)
        repo.sync()
        fixtures.notifier.events.clear()

        api.value = validFeed.replace("\"10:30\":2", "\"10:30\":1")
        repo.sync()

        assertTrue(fixtures.notifier.events.any { it.first == ScheduleChangeKind.UPDATED })
    }

    @Test
    fun `unpublished day becoming published notifies`() = runBlocking {
        val schedules = FakeScheduleDao()
        val queues = FakeQueueDao()
        val meta = FakeSyncMetaDao()
        val notifier = FakeChangeNotifier()
        schedules.insertDay(cachedDay().copy(status = "NOT_PUBLISHED"))
        meta.upsert(
            SyncMetaEntity(
                lastFetchedAt = oldFetch,
                lastSuccessfulAt = oldFetch,
                sourceStatus = SourceStatus.OK.name,
                consecutiveFailures = 0,
                schemaVersion = 1,
            ),
        )
        val repo = ScheduleRepositoryImpl(
            schedules, queues, meta,
            RemoteFeedDataSource(MutableOutageApi(validFeed), json, SvitloFeedMapper()),
            FakeOfficialSource(null), FakeOfficialFormSource(), FixedClock(now), FakeSettings(queueId), notifier,
        )

        repo.sync()

        assertTrue(notifier.events.any { it.first == ScheduleChangeKind.PUBLISHED })
    }

    @Test
    fun `first ever sync does not notify about changes`() = runBlocking {
        val schedules = FakeScheduleDao()
        val queues = FakeQueueDao()
        val meta = FakeSyncMetaDao()
        val notifier = FakeChangeNotifier()
        val repo = ScheduleRepositoryImpl(
            schedules, queues, meta,
            RemoteFeedDataSource(MutableOutageApi(validFeed), json, SvitloFeedMapper()),
            FakeOfficialSource(null), FakeOfficialFormSource(), FixedClock(now), FakeSettings(queueId), notifier,
        )

        repo.sync()

        assertTrue(notifier.events.isEmpty())
    }

    @Test
    fun `change notification only fires for selected queue`() = runBlocking {
        val api = MutableOutageApi(validFeed)
        val (repo, fixtures) = repository(api, FakeOfficialSource(null))
        repo.sync()
        fixtures.notifier.events.clear()

        // Change every queue except the selected one (volynoblenergo:1.1).
        api.value = validFeed
            .replace("\"1.1\":", "\"X.1\":")
            .replace("\"1.2\":", "\"X.2\":")
            .replace("\"2.1\":", "\"X.3\":")
            .replace("\"2.2\":", "\"X.4\":")
            .replace("\"3.1\":", "\"X.5\":")
            .replace("\"3.2\":", "\"X.6\":")
            .replace("\"4.1\":", "\"X.7\":")
            .replace("\"4.2\":", "\"X.8\":")
            .replace("\"5.1\":", "\"X.9\":")
            .replace("\"5.2\":", "\"X.10\":")
            .replace("\"6.1\":", "\"X.11\":")
            .replace("\"6.2\":", "\"X.12\":")
        repo.sync()

        assertTrue(fixtures.notifier.events.isEmpty())
    }

    @Test
    fun `official publication time is stored as sourceUpdatedAt`() = runBlocking {
        val published = Instant.parse("2026-11-20T19:00:00Z")
        val official = FakeOfficialSource(OfficialSourceMetadata(published, "/media/GPV.png"))
        val (repo, fixtures) = repository(MutableOutageApi(validFeed), official)

        repo.sync()

        val stored = fixtures.schedules.getDay(queueId, day)
        assertNotNull(stored)
        assertEquals(published.toEpochMilliseconds(), stored!!.sourceUpdatedAt)
        assertEquals("/media/GPV.png", stored.imageUrl)
        val meta = fixtures.meta.current()!!
        assertEquals(published.toEpochMilliseconds(), meta.officialPublishedAt)
        assertEquals(published.toEpochMilliseconds(), meta.lastMatchedOfficialAt)
    }

    @Test
    fun `newer official marker without feed change is flagged STALE_UPSTREAM`() = runBlocking {
        val api = MutableOutageApi(validFeed)
        val first = Instant.parse("2026-11-20T18:00:00Z")
        val official = MutableOfficialSource(OfficialSourceMetadata(first, "/media/old.png"))
        val (repo, fixtures) = repository(api, official)

        repo.sync()
        assertEquals(SourceStatus.OK.name, fixtures.meta.current()!!.sourceStatus)

        official.value = OfficialSourceMetadata(
            Instant.parse("2026-11-20T20:00:00Z"), "/media/new.png",
        )
        repo.sync()

        assertEquals(SourceStatus.STALE_UPSTREAM.name, fixtures.meta.current()!!.sourceStatus)
        assertEquals(first.toEpochMilliseconds(), fixtures.meta.current()!!.lastMatchedOfficialAt)
    }

    @Test
    fun `feed catching up clears STALE_UPSTREAM`() = runBlocking {
        val api = MutableOutageApi(validFeed)
        val official = MutableOfficialSource(
            OfficialSourceMetadata(Instant.parse("2026-11-20T18:00:00Z"), "/media/old.png"),
        )
        val (repo, fixtures) = repository(api, official)
        repo.sync()

        val newer = Instant.parse("2026-11-20T20:00:00Z")
        official.value = OfficialSourceMetadata(newer, "/media/new.png")
        repo.sync()
        assertEquals(SourceStatus.STALE_UPSTREAM.name, fixtures.meta.current()!!.sourceStatus)

        api.value = validFeed.replace("\"10:30\":2", "\"10:30\":1")
        repo.sync()

        assertEquals(SourceStatus.OK.name, fixtures.meta.current()!!.sourceStatus)
        assertEquals(newer.toEpochMilliseconds(), fixtures.meta.current()!!.lastMatchedOfficialAt)
    }
}

internal class FixedClock(private val instant: Instant) : Clock {
    override fun now(): Instant = instant
    override fun kyivNow(): ZonedDateTime = ZonedDateTime.ofInstant(
        java.time.Instant.ofEpochMilli(instant.toEpochMilliseconds()),
        ua.outage.volyn.domain.time.ScheduleTime.KYIV_ZONE_ID,
    )
}

internal class FakeScheduleDao : ScheduleDao {
    var replaceCount: Int = 0
        private set
    private val days = mutableMapOf<String, DayScheduleEntity>()
    private val intervalMap = mutableMapOf<String, List<OutageIntervalEntity>>()
    private val dayFlows = mutableMapOf<String, MutableStateFlow<DayScheduleEntity?>>()
    private val intervalFlows = mutableMapOf<String, MutableStateFlow<List<OutageIntervalEntity>>>()

    private fun key(queueId: String, day: String) = "$queueId|$day"

    override fun observeDay(queueId: String, day: String): Flow<DayScheduleEntity?> =
        dayFlows.getOrPut(key(queueId, day)) { MutableStateFlow(days[key(queueId, day)]) }

    override fun observeIntervals(queueId: String, day: String): Flow<List<OutageIntervalEntity>> =
        intervalFlows.getOrPut(key(queueId, day)) {
            MutableStateFlow(intervalMap[key(queueId, day)] ?: emptyList())
        }

    override suspend fun getDay(queueId: String, day: String): DayScheduleEntity? = days[key(queueId, day)]

    override suspend fun getIntervals(queueId: String, day: String): List<OutageIntervalEntity> =
        intervalMap[key(queueId, day)] ?: emptyList()

    override suspend fun replaceDay(day: DayScheduleEntity, intervals: List<OutageIntervalEntity>) {
        replaceCount++
        deleteDay(day.queueId, day.day)
        insertDay(day)
        if (intervals.isNotEmpty()) insertIntervals(intervals)
    }

    override suspend fun deleteDay(queueId: String, day: String) {
        val k = key(queueId, day)
        days.remove(k)
        intervalMap.remove(k)
        dayFlows[k]?.value = null
        intervalFlows[k]?.value = emptyList()
    }

    override suspend fun insertDay(day: DayScheduleEntity) {
        val k = key(day.queueId, day.day)
        days[k] = day
        dayFlows[k]?.value = day
    }

    override suspend fun insertIntervals(intervals: List<OutageIntervalEntity>) {
        if (intervals.isEmpty()) return
        val first = intervals.first()
        val k = key(first.queueId, first.dayKey)
        val updated = (intervalMap[k] ?: emptyList()) + intervals
        intervalMap[k] = updated
        intervalFlows[k]?.value = updated
    }

    fun intervalsSnapshot(): List<OutageIntervalEntity> = intervalMap.values.flatten()
}

internal class FakeQueueDao : QueueDao {
    private val queues = mutableMapOf<String, QueueEntity>()
    private val flow = MutableStateFlow<List<QueueEntity>>(emptyList())

    override fun observeAll(): Flow<List<QueueEntity>> = flow
    override fun observeById(id: String): Flow<QueueEntity?> =
        MutableStateFlow(queues[id])

    override suspend fun getById(id: String): QueueEntity? = queues[id]

    override suspend fun upsertAll(items: List<QueueEntity>) {
        items.forEach { queues[it.id] = it }
        flow.value = queues.values.toList()
    }

    override suspend fun upsertOperators(items: List<OperatorEntity>) = Unit
}

internal class FakeSyncMetaDao : SyncMetaDao {
    private val state = MutableStateFlow<SyncMetaEntity?>(null)
    override fun observe(): Flow<SyncMetaEntity?> = state
    override suspend fun getOnce(): SyncMetaEntity? = state.value
    override suspend fun upsert(meta: SyncMetaEntity) { state.value = meta }
    fun current(): SyncMetaEntity? = state.value
}

internal class FakeSettings(
    private val selected: String?,
    private val profile: ua.outage.volyn.domain.model.AddressProfile? = null,
    private var lastFormFetch: Instant? = null,
) : SettingsRepository {
    override fun observeSelectedQueueId(): Flow<String?> = MutableStateFlow(selected)
    override suspend fun selectedQueueId(): String? = selected
    override suspend fun setSelectedQueue(queue: Queue) = Unit
    override suspend fun clearSelectedQueue() = Unit
    override fun observeNotificationsEnabled(): Flow<Boolean> = MutableStateFlow(true)
    override suspend fun notificationsEnabled(): Boolean = true
    override suspend fun setNotificationsEnabled(enabled: Boolean) = Unit
    override suspend fun notifyOffsetMinutes(): Int = 30
    override suspend fun scheduledAlarmIds(): Set<String> = emptySet()
    override suspend fun setScheduledAlarmIds(ids: Set<String>) = Unit
    override fun observeAddresses(): Flow<List<ua.outage.volyn.domain.model.AddressProfile>> =
        MutableStateFlow(listOfNotNull(profile))
    override fun observeActiveAddress(): Flow<ua.outage.volyn.domain.model.AddressProfile?> =
        MutableStateFlow(profile)
    override suspend fun activeAddress(): ua.outage.volyn.domain.model.AddressProfile? = profile
    override suspend fun saveAddress(profile: ua.outage.volyn.domain.model.AddressProfile) = Unit
    override suspend fun setActiveAddress(id: String) = Unit
    override suspend fun renameAddress(id: String, label: String) = Unit
    override suspend fun deleteAddress(id: String) = Unit
    override suspend fun lastFormFetchAt(): Instant? = lastFormFetch
    override suspend fun setFormFetch(fetchedAt: Instant) {
        lastFormFetch = fetchedAt
    }
}

internal class FakeOfficialFormSource(
    private var responses: Map<kotlinx.datetime.LocalDate, ua.outage.volyn.data.remote.RawFormResponse> = emptyMap(),
) : ua.outage.volyn.data.remote.OfficialFormDataSource {
    val calls = mutableListOf<kotlinx.datetime.LocalDate>()
    fun setResponses(map: Map<kotlinx.datetime.LocalDate, ua.outage.volyn.data.remote.RawFormResponse>) {
        responses = map
    }

    override suspend fun fetchSchedule(
        city: String,
        street: String,
        requestedDate: kotlinx.datetime.LocalDate,
    ): ua.outage.volyn.data.remote.RawFormResponse {
        calls += requestedDate
        return responses[requestedDate] ?: ua.outage.volyn.data.remote.RawFormResponse(
            html = "",
            availableDates = listOf(requestedDate),
            fetchedAt = kotlinx.datetime.Instant.parse("2026-11-25T18:00:00Z"),
            state = ua.outage.volyn.data.remote.AddressFormState.NO_MATCH,
        )
    }

    override suspend fun fetchAddressQueues(
        city: String,
        street: String,
    ): ua.outage.volyn.data.remote.RawFormResponse = ua.outage.volyn.data.remote.RawFormResponse(
        html = "",
        availableDates = emptyList(),
        fetchedAt = kotlinx.datetime.Instant.parse("2026-11-25T18:00:00Z"),
        state = ua.outage.volyn.data.remote.AddressFormState.NO_MATCH,
    )
}

internal class FakeChangeNotifier : ScheduleChangeNotifier {
    val events = mutableListOf<Pair<ScheduleChangeKind, String>>()
    override suspend fun notify(
        queue: Queue,
        day: kotlinx.datetime.LocalDate,
        kind: ScheduleChangeKind,
        highlightStart: Int?,
    ) {
        events += kind to day.toString()
    }
}

internal class MutableOutageApi(var value: String) : OutageApi {
    override suspend fun fetchRawFeed(): String = value
}

internal class FakeOfficialSource(private val value: OfficialSourceMetadata?) : OfficialOptionsDataSource {
    override suspend fun fetchTodayMarker(): OfficialSourceMetadata? = value
}

internal class MutableOfficialSource(var value: OfficialSourceMetadata?) : OfficialOptionsDataSource {
    override suspend fun fetchTodayMarker(): OfficialSourceMetadata? = value
}
