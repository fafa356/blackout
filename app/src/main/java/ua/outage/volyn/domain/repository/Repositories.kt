package ua.outage.volyn.domain.repository

import kotlinx.datetime.LocalDate
import kotlinx.datetime.Instant
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.domain.model.DaySchedule
import ua.outage.volyn.domain.model.Queue
import ua.outage.volyn.domain.model.SyncMeta

enum class SyncOutcome { UPDATED }

interface ScheduleRepository {
    fun observeQueue(queueId: String): kotlinx.coroutines.flow.Flow<Queue?>
    fun observeAllQueues(): kotlinx.coroutines.flow.Flow<List<Queue>>
    fun observeDay(queueId: String, day: LocalDate): kotlinx.coroutines.flow.Flow<DaySchedule?>
    fun observeSyncMeta(): kotlinx.coroutines.flow.Flow<SyncMeta>
    suspend fun sync(manual: Boolean = false, forceForm: Boolean = false): Result<SyncOutcome>
    suspend fun seedQueues(queues: List<Queue>)
}

interface SettingsRepository {
    fun observeSelectedQueueId(): kotlinx.coroutines.flow.Flow<String?>
    suspend fun selectedQueueId(): String?
    suspend fun setSelectedQueue(queue: Queue)
    suspend fun clearSelectedQueue()

    fun observeNotificationsEnabled(): kotlinx.coroutines.flow.Flow<Boolean>
    suspend fun notificationsEnabled(): Boolean
    suspend fun setNotificationsEnabled(enabled: Boolean)

    suspend fun notifyOffsetMinutes(): Int
    suspend fun scheduledAlarmIds(): Set<String>
    suspend fun setScheduledAlarmIds(ids: Set<String>)

    fun observeAddresses(): kotlinx.coroutines.flow.Flow<List<AddressProfile>>
    fun observeActiveAddress(): kotlinx.coroutines.flow.Flow<AddressProfile?>
    suspend fun activeAddress(): AddressProfile?
    suspend fun saveAddress(profile: AddressProfile)
    suspend fun setActiveAddress(id: String)
    suspend fun renameAddress(id: String, label: String)
    suspend fun deleteAddress(id: String)

    suspend fun lastFormFetchAt(): Instant?
    suspend fun setFormFetch(fetchedAt: Instant)
}

/** Small abstraction so tests never depend on the real clock or Android. */
interface Clock {
    fun now(): Instant
    fun kyivNow(): java.time.ZonedDateTime
}
