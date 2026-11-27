package ua.outage.volyn.data.local.mappers

import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import ua.outage.volyn.data.local.entities.AddressEntity
import ua.outage.volyn.data.local.entities.DayScheduleEntity
import ua.outage.volyn.data.local.entities.OutageIntervalEntity
import ua.outage.volyn.data.local.entities.QueueEntity
import ua.outage.volyn.data.local.entities.SyncMetaEntity
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.DayStatus
import ua.outage.volyn.domain.model.IntervalKind
import ua.outage.volyn.domain.model.OperatorId
import ua.outage.volyn.domain.model.OutageInterval
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.model.ScheduleSource
import ua.outage.volyn.domain.model.SourceStatus
import ua.outage.volyn.domain.model.SyncMeta

fun QueueEntity.toDomain(): Queue? {
    val operator = OperatorId.fromRaw(operatorId) ?: return null
    return Queue(id, operator, code, localityName)
}

fun DayScheduleEntity.toDomain(intervals: List<OutageIntervalEntity>): DaySchedule = DaySchedule(
    day = LocalDate.parse(day),
    queueId = queueId,
    status = DayStatus.entries.firstOrNull { it.name == status } ?: DayStatus.SOURCE_ERROR,
    sourceUpdatedAt = sourceUpdatedAt?.let { Instant.fromEpochMilliseconds(it) },
    fetchedAt = Instant.fromEpochMilliseconds(fetchedAt),
    sourceName = sourceName,
    imageUrl = imageUrl,
    intervals = intervals.map { it.toDomain() },
    source = ScheduleSource.entries.firstOrNull { it.name == source } ?: ScheduleSource.PROXY,
)

fun OutageIntervalEntity.toDomain(): OutageInterval = OutageInterval(
    startMinuteOfDay = startMin,
    endMinuteOfDay = endMin,
    kind = IntervalKind.entries.firstOrNull { it.name == kind } ?: IntervalKind.PLANNED,
)

fun SyncMetaEntity?.toDomain(): SyncMeta = this?.let {
    SyncMeta(
        lastFetchedAt = it.lastFetchedAt?.let { ms -> Instant.fromEpochMilliseconds(ms) },
        lastSuccessfulAt = it.lastSuccessfulAt?.let { ms -> Instant.fromEpochMilliseconds(ms) },
        sourceStatus = SourceStatus.entries.firstOrNull { s -> s.name == it.sourceStatus }
            ?: SourceStatus.UNKNOWN,
        consecutiveFailures = it.consecutiveFailures,
        schemaVersion = it.schemaVersion,
        officialPublishedAt = it.officialPublishedAt?.let { ms -> Instant.fromEpochMilliseconds(ms) },
        officialImageUrl = it.officialImageUrl,
        lastMatchedOfficialAt = it.lastMatchedOfficialAt?.let { ms -> Instant.fromEpochMilliseconds(ms) },
        formPublishedAt = it.formPublishedAt?.let { ms -> Instant.fromEpochMilliseconds(ms) },
        formLastMatchedAt = it.formLastMatchedAt?.let { ms -> Instant.fromEpochMilliseconds(ms) },
        addressStatus = it.addressStatus,
    )
} ?: SyncMeta.EMPTY

fun AddressEntity.toDomain(): AddressProfile = AddressProfile(
    id = id,
    label = label,
    city = city,
    street = street,
    house = house,
    queueId = queueId,
    gpvQueueCode = gpvQueueCode,
    isExempt = isExempt,
    verifiedAt = Instant.fromEpochMilliseconds(verifiedAt),
)

fun AddressProfile.toEntity(sortOrder: Int): AddressEntity = AddressEntity(
    id = id,
    label = label,
    sortOrder = sortOrder,
    city = city,
    street = street,
    house = house,
    queueId = queueId,
    gpvQueueCode = gpvQueueCode,
    isExempt = isExempt,
    verifiedAt = verifiedAt.toEpochMilliseconds(),
)
