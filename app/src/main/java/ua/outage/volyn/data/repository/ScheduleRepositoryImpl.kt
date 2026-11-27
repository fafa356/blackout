package ua.outage.volyn.data.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerializationException
import ua.outage.volyn.data.local.dao.QueueDao
import ua.outage.volyn.data.local.dao.ScheduleDao
import ua.outage.volyn.data.local.dao.SyncMetaDao
import ua.outage.volyn.data.local.entities.DayScheduleEntity
import ua.outage.volyn.data.local.entities.OperatorEntity
import ua.outage.volyn.data.local.entities.OutageIntervalEntity
import ua.outage.volyn.data.local.entities.QueueEntity
import ua.outage.volyn.data.local.entities.SyncMetaEntity
import ua.outage.volyn.data.local.mappers.toDomain
import ua.outage.volyn.data.remote.AddressFormState
import ua.outage.volyn.data.remote.FeedParseException
import ua.outage.volyn.data.remote.NormalizedFeed
import ua.outage.volyn.data.remote.OfficialFormDataSource
import ua.outage.volyn.data.remote.OfficialFormParser
import ua.outage.volyn.data.remote.OFFICIAL_FORM_SOURCE_NAME
import ua.outage.volyn.data.remote.OfficialDayResult
import ua.outage.volyn.data.remote.OfficialOptionsDataSource
import ua.outage.volyn.data.remote.OfficialSourceMetadata
import ua.outage.volyn.data.remote.ScheduleHasher
import ua.outage.volyn.data.remote.RemoteFeedDataSource
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.model.SourceStatus
import ua.outage.volyn.domain.repository.ScheduleChangeKind
import ua.outage.volyn.domain.repository.ScheduleChangeNotifier
import ua.outage.volyn.domain.repository.Clock
import ua.outage.volyn.domain.repository.SettingsRepository
import ua.outage.volyn.domain.time.ScheduleTime
import ua.outage.volyn.domain.time.SyncSchedule
import ua.outage.volyn.domain.repository.ScheduleRepository
import ua.outage.volyn.domain.repository.SyncOutcome
import java.io.IOException

/**
 * Single source of truth: reads always come from Room. A failed or malformed
 * network response only updates sync_meta — it never clears cached schedules.
 * The official form overrides `svitlo-proxy` only for the selected queue.
 */
class ScheduleRepositoryImpl(
    private val scheduleDao: ScheduleDao,
    private val queueDao: QueueDao,
    private val syncMetaDao: SyncMetaDao,
    private val remote: RemoteFeedDataSource,
    private val officialSource: OfficialOptionsDataSource,
    private val formSource: OfficialFormDataSource,
    private val clock: Clock,
    private val settings: SettingsRepository,
    private val changeNotifier: ScheduleChangeNotifier,
) : ScheduleRepository {

    override fun observeQueue(queueId: String): Flow<Queue?> =
        queueDao.observeById(queueId).map { it?.toDomain() }

    override fun observeAllQueues(): Flow<List<Queue>> =
        queueDao.observeAll().map { list -> list.mapNotNull { it.toDomain() } }

    override fun observeDay(queueId: String, day: LocalDate): Flow<DaySchedule?> {
        val key = day.toString()
        return combine(
            scheduleDao.observeDay(queueId, key),
            scheduleDao.observeIntervals(queueId, key),
        ) { entity, intervals -> entity?.toDomain(intervals) }
    }

    override fun observeSyncMeta(): Flow<ua.outage.volyn.domain.model.SyncMeta> =
        syncMetaDao.observe().map { it.toDomain() }

    override suspend fun seedQueues(queues: List<Queue>) {
        queueDao.upsertAll(queues.map {
            QueueEntity(it.id, it.operator.rawId, it.code, it.localityName)
        })
    }

    override suspend fun sync(manual: Boolean, forceForm: Boolean): Result<SyncOutcome> = try {
        val now = clock.now()
        val previous = syncMetaDao.getOnce().toDomain()
        val isFirstSync = previous.lastSuccessfulAt == null
        val selectedQueueId = settings.selectedQueueId()
        val profile = settings.activeAddress()
        val kyivNow = clock.kyivNow()
        val today = ScheduleTime.kyivDate(kyivNow)
        val tomorrow = ScheduleTime.plusDays(today, 1)
        val nowMinute = ScheduleTime.minuteOfDay(kyivNow)

        val oldDays = if (selectedQueueId == null) emptyMap() else mapOf(
            today to loadDay(selectedQueueId, today),
            tomorrow to loadDay(selectedQueueId, tomorrow),
        )

        // Best-effort PNG marker; never blocks the feed.
        val official = officialSource.fetchTodayMarker()
        val feed = remote.load(now)
        val feedChanged = writeFeed(feed, official)

        val form = if (profile == null || !shouldFetchForm(now, manual, forceForm)) {
            FormOutcome(false, null, previous.formPublishedAt, null, null)
        } else {
            fetchAndMergeForm(profile, selectedQueueId, today, tomorrow, previous, now)
        }

        // Notify once, after the final merge, using the resulting Room state.
        if (!isFirstSync && selectedQueueId != null) {
            notifyIfChanged(selectedQueueId, today, tomorrow, oldDays, nowMinute)
        }

        val nowAfter = clock.now()
        val officialPublishedAt = official?.publishedAt ?: previous.officialPublishedAt
        val officialImageUrl = official?.imagePath ?: previous.officialImageUrl
        val officialIsNewer = official?.isNewerThan(
            OfficialSourceMetadata(previous.officialPublishedAt, previous.officialImageUrl),
        ) == true
        val lastMatched = if (isFirstSync || feedChanged || form.changed || !officialIsNewer) {
            officialPublishedAt ?: previous.lastMatchedOfficialAt
        } else {
            previous.lastMatchedOfficialAt
        }
        val staleUpstream = officialPublishedAt != null &&
            lastMatched != null &&
            officialPublishedAt > lastMatched

        val status = form.status ?: if (staleUpstream) {
            SourceStatus.STALE_UPSTREAM
        } else {
            SourceStatus.OK
        }

        syncMetaDao.upsert(
            SyncMetaEntity(
                lastFetchedAt = nowAfter.toEpochMilliseconds(),
                lastSuccessfulAt = nowAfter.toEpochMilliseconds(),
                sourceStatus = status.name,
                consecutiveFailures = 0,
                schemaVersion = SUPPORTED_SCHEMA_VERSION,
                officialPublishedAt = officialPublishedAt?.toEpochMilliseconds(),
                officialImageUrl = officialImageUrl,
                lastMatchedOfficialAt = lastMatched?.toEpochMilliseconds(),
                formPublishedAt = form.publishedAt?.toEpochMilliseconds(),
                formLastMatchedAt = form.lastMatchedAt?.toEpochMilliseconds()
                    ?: previous.formLastMatchedAt?.toEpochMilliseconds(),
                addressStatus = form.addressStatus?.name ?: previous.addressStatus,
            )
        )
        Result.success(SyncOutcome.UPDATED)
    } catch (e: FeedParseException) {
        recordFailure(SourceStatus.PARSE_ERROR)
        Result.failure(e)
    } catch (e: SerializationException) {
        recordFailure(SourceStatus.PARSE_ERROR)
        Result.failure(e)
    } catch (e: IOException) {
        recordFailure(SourceStatus.TIMEOUT)
        Result.failure(e)
    } catch (e: SecurityException) {
        recordFailure(SourceStatus.TIMEOUT)
        Result.failure(e)
    } catch (e: Exception) {
        val status = if (e::class.simpleName.orEmpty().contains("Http")) {
            SourceStatus.HTTP_ERROR
        } else {
            SourceStatus.UNKNOWN
        }
        recordFailure(status)
        Result.failure(e)
    }

    private suspend fun shouldFetchForm(
        now: Instant,
        manual: Boolean,
        forceForm: Boolean,
    ): Boolean {
        if (forceForm) return true
        val last = settings.lastFormFetchAt() ?: return true
        val minutes = if (manual) {
            SyncSchedule.MANUAL_REFRESH_COOLDOWN_MINUTES
        } else {
            SyncSchedule.FORM_PERIOD_MINUTES
        }
        return now.toEpochMilliseconds() - last.toEpochMilliseconds() >= minutes * 60_000L
    }

    private suspend fun fetchAndMergeForm(
        profile: ua.outage.volyn.domain.model.AddressProfile,
        selectedQueueId: String?,
        today: LocalDate,
        tomorrow: LocalDate,
        previous: ua.outage.volyn.domain.model.SyncMeta,
        now: Instant,
    ): FormOutcome {
        val todayResponse = formSource.fetchSchedule(profile.city, profile.street, today)
        val tomorrowResponse = formSource.fetchSchedule(profile.city, profile.street, tomorrow)
        val fetchedAt = maxOf(todayResponse.fetchedAt, tomorrowResponse.fetchedAt)
        val todayParsed = parse(todayResponse)
        val tomorrowParsed = parse(tomorrowResponse)
        // Only the marker actually present in this response describes this fetch.
        // Reusing an older marker would print yesterday's HH:mm as today's update.
        val marker = todayParsed.marker ?: tomorrowParsed.marker
        settings.setFormFetch(fetchedAt)

        val failed = listOf(todayParsed.state, tomorrowParsed.state).firstOrNull {
            it != AddressFormState.OK && it != AddressFormState.NO_MATCH
        }
        if (failed != null) {
            // Keep every cached day intact.
            return FormOutcome(
                changed = false,
                status = when (failed) {
                    AddressFormState.TIMEOUT -> SourceStatus.TIMEOUT
                    AddressFormState.HTTP_ERROR -> SourceStatus.HTTP_ERROR
                    AddressFormState.OFFLINE -> SourceStatus.TIMEOUT
                    else -> SourceStatus.PARSE_ERROR
                },
                publishedAt = marker ?: previous.formPublishedAt,
                lastMatchedAt = null,
                addressStatus = failed,
            )
        }

        var changed = false
        var addressStatus: AddressFormState? = null
        if (selectedQueueId != null && todayParsed.state == AddressFormState.OK) {
            changed = applyFormDay(selectedQueueId, todayParsed.results, marker) || changed
        }
        if (selectedQueueId != null && tomorrowParsed.state == AddressFormState.OK) {
            changed = applyFormDay(selectedQueueId, tomorrowParsed.results, marker) || changed
        } else if (
            selectedQueueId != null &&
            tomorrowParsed.state == AddressFormState.NO_MATCH &&
            todayParsed.state == AddressFormState.OK
        ) {
            // A verified address with an unpublished tomorrow must never wipe a
            // previously published cached day.
            addressStatus = AddressFormState.NOT_PUBLISHED
        } else if (todayParsed.state == AddressFormState.NO_MATCH) {
            addressStatus = AddressFormState.NO_MATCH
        }

        return FormOutcome(
            changed = changed,
            status = null,
            publishedAt = marker ?: previous.formPublishedAt,
            lastMatchedAt = if (changed) marker else null,
            addressStatus = addressStatus,
        )
    }

    private fun parse(response: ua.outage.volyn.data.remote.RawFormResponse) =
        if (response.state == AddressFormState.OK) {
            OfficialFormParser.parseSchedule(response.html, response.fetchedAt)
        } else {
            ua.outage.volyn.data.remote.FormParseResult(response.state, emptyList(), null)
        }

    private suspend fun applyFormDay(
        queueId: String,
        results: List<OfficialDayResult>,
        fallbackMarker: Instant?,
    ): Boolean {
        val own = results.filter { it.queueId == queueId }
        own.forEach { result ->
            val publishedAt = result.marker ?: fallbackMarker
            val intervals = result.intervals.sortedBy { it.startMinuteOfDay }
            val schedule = DaySchedule(
                day = result.day,
                queueId = queueId,
                status = DayStatus.PUBLISHED,
                sourceUpdatedAt = publishedAt,
                fetchedAt = result.fetchedAt,
                sourceName = OFFICIAL_FORM_SOURCE_NAME,
                imageUrl = null,
                intervals = intervals,
                source = ua.outage.volyn.domain.model.ScheduleSource.FORM,
            )
            val old = scheduleDao.getDay(queueId, result.day.toString())
            scheduleDao.replaceDay(
                DayScheduleEntity(
                    day = result.day.toString(),
                    queueId = queueId,
                    status = DayStatus.PUBLISHED.name,
                    sourceUpdatedAt = publishedAt?.toEpochMilliseconds() ?: old?.sourceUpdatedAt,
                    fetchedAt = result.fetchedAt.toEpochMilliseconds(),
                    sourceName = OFFICIAL_FORM_SOURCE_NAME,
                    imageUrl = old?.imageUrl,
                    hash = ScheduleHasher.hash(schedule),
                    source = ua.outage.volyn.domain.model.ScheduleSource.FORM.name,
                ),
                intervals.map {
                    OutageIntervalEntity(
                        dayKey = result.day.toString(),
                        queueId = queueId,
                        startMin = it.startMinuteOfDay,
                        endMin = it.endMinuteOfDay,
                        kind = it.kind.name,
                    )
                },
            )
        }
        return own.isNotEmpty()
    }

    private suspend fun loadDay(queueId: String, day: LocalDate): DayScheduleEntity? =
        scheduleDao.getDay(queueId, day.toString())

    private suspend fun notifyIfChanged(
        queueId: String,
        today: LocalDate,
        tomorrow: LocalDate,
        oldDays: Map<LocalDate, DayScheduleEntity?>,
        nowMinute: Int,
    ) {
        for (day in listOf(today, tomorrow)) {
            val old = oldDays[day]
            val current = loadDay(queueId, day) ?: continue
            if (current.hash == old?.hash) continue
            if (!sameStatus(current.status, DayStatus.PUBLISHED)) continue
            val kind = if (old == null || sameStatus(old.status, DayStatus.NOT_PUBLISHED)) {
                // "Not published" becoming published is news, not just an edit.
                ScheduleChangeKind.PUBLISHED
            } else if (sameStatus(old.status, DayStatus.PUBLISHED)) {
                ScheduleChangeKind.UPDATED
            } else {
                continue
            }
            val intervals = scheduleDao.getIntervals(queueId, day.toString())
            val highlight = intervals.firstOrNull { it.endMin > nowMinute }?.startMin
                ?: intervals.firstOrNull()?.startMin
            val queue = queueDao.getById(queueId)?.toDomain() ?: continue
            changeNotifier.notify(queue, day, kind, highlight)
            break // one notification per sync
        }
    }

    /** Legacy rows may store the enum name in lower case. */
    private fun sameStatus(stored: String, status: DayStatus): Boolean =
        stored.equals(status.name, ignoreCase = true)

    /** Writes the proxy layer; notifications are handled after the form merge. */
    private suspend fun writeFeed(
        feed: NormalizedFeed,
        official: OfficialSourceMetadata?,
    ): Boolean {
        var changed = false
        queueDao.upsertOperators(feed.operators.map { (id, name) ->
            OperatorEntity(id.rawId, name, id.ordinal)
        })
        val queueEntities = feed.queues.map {
            QueueEntity(it.id, it.operator.rawId, it.code, it.localityName)
        }.sortedBy { it.id }
        if (queueDao.observeAll().first().sortedBy { it.id } != queueEntities) {
            queueDao.upsertAll(queueEntities)
        }
        feed.schedules.forEach { schedule ->
            val newHash = ScheduleHasher.hash(schedule)
            val old = scheduleDao.getDay(schedule.queueId, schedule.day.toString())
            // The official form is authoritative for its days: never let the proxy
            // overwrite it on a cycle where the form is behind its cooldown.
            if (old?.source == ua.outage.volyn.domain.model.ScheduleSource.FORM.name) return@forEach
            val publishedAt = (official?.publishedAt ?: schedule.sourceUpdatedAt)
                ?.toEpochMilliseconds() ?: old?.sourceUpdatedAt
            val imageUrl = official?.imagePath ?: schedule.imageUrl ?: old?.imageUrl
            // Most cycles change nothing. Avoid ~24 delete/insert transactions (and
            // the Flow invalidations they cause) when the payload is identical.
            if (old?.hash == newHash && old.sourceUpdatedAt == publishedAt && old.imageUrl == imageUrl) {
                return@forEach
            }
            if (old?.hash != newHash) changed = true
            scheduleDao.replaceDay(
                DayScheduleEntity(
                    day = schedule.day.toString(),
                    queueId = schedule.queueId,
                    status = schedule.status.name,
                    sourceUpdatedAt = publishedAt,
                    fetchedAt = schedule.fetchedAt.toEpochMilliseconds(),
                    sourceName = schedule.sourceName,
                    imageUrl = imageUrl,
                    hash = newHash,
                    source = ua.outage.volyn.domain.model.ScheduleSource.PROXY.name,
                ),
                schedule.intervals.map {
                    OutageIntervalEntity(
                        dayKey = schedule.day.toString(),
                        queueId = schedule.queueId,
                        startMin = it.startMinuteOfDay,
                        endMin = it.endMinuteOfDay,
                        kind = it.kind.name,
                    )
                },
            )
        }
        return changed
    }

    private suspend fun recordFailure(status: SourceStatus) {
        val previous = syncMetaDao.getOnce().toDomain()
        syncMetaDao.upsert(
            SyncMetaEntity(
                lastFetchedAt = clock.now().toEpochMilliseconds(),
                lastSuccessfulAt = previous.lastSuccessfulAt?.toEpochMilliseconds(),
                sourceStatus = status.name,
                consecutiveFailures = previous.consecutiveFailures + 1,
                schemaVersion = previous.schemaVersion,
                officialPublishedAt = previous.officialPublishedAt?.toEpochMilliseconds(),
                officialImageUrl = previous.officialImageUrl,
                lastMatchedOfficialAt = previous.lastMatchedOfficialAt?.toEpochMilliseconds(),
                formPublishedAt = previous.formPublishedAt?.toEpochMilliseconds(),
                formLastMatchedAt = previous.formLastMatchedAt?.toEpochMilliseconds(),
                addressStatus = previous.addressStatus,
            )
        )
    }

    private data class FormOutcome(
        val changed: Boolean,
        val status: SourceStatus?,
        val publishedAt: Instant?,
        val lastMatchedAt: Instant?,
        val addressStatus: AddressFormState?,
    )

    private companion object {
        const val SUPPORTED_SCHEMA_VERSION = 1
    }
}
