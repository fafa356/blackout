package ua.outage.volyn.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import ua.outage.volyn.data.local.entities.AddressEntity
import ua.outage.volyn.data.local.entities.DayScheduleEntity
import ua.outage.volyn.data.local.entities.OperatorEntity
import ua.outage.volyn.data.local.entities.OutageIntervalEntity
import ua.outage.volyn.data.local.entities.QueueEntity
import ua.outage.volyn.data.local.entities.SyncMetaEntity

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM days WHERE queueId = :queueId AND day = :day LIMIT 1")
    fun observeDay(queueId: String, day: String): Flow<DayScheduleEntity?>

    @Query("SELECT * FROM intervals WHERE queueId = :queueId AND dayKey = :day ORDER BY startMin ASC")
    fun observeIntervals(queueId: String, day: String): Flow<List<OutageIntervalEntity>>

    @Query("SELECT * FROM days WHERE queueId = :queueId AND day = :day LIMIT 1")
    suspend fun getDay(queueId: String, day: String): DayScheduleEntity?

    @Query("SELECT * FROM intervals WHERE queueId = :queueId AND dayKey = :day ORDER BY startMin ASC")
    suspend fun getIntervals(queueId: String, day: String): List<OutageIntervalEntity>

    @Transaction
    suspend fun replaceDay(day: DayScheduleEntity, intervals: List<OutageIntervalEntity>) {
        deleteDay(day.queueId, day.day)
        insertDay(day)
        if (intervals.isNotEmpty()) insertIntervals(intervals)
    }

    @Query("DELETE FROM days WHERE queueId = :queueId AND day = :day")
    suspend fun deleteDay(queueId: String, day: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDay(day: DayScheduleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIntervals(intervals: List<OutageIntervalEntity>)
}

@Dao
interface QueueDao {
    @Query("SELECT * FROM queues ORDER BY id ASC")
    fun observeAll(): Flow<List<QueueEntity>>

    @Query("SELECT * FROM queues WHERE id = :id LIMIT 1")
    fun observeById(id: String): Flow<QueueEntity?>

    @Query("SELECT * FROM queues WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): QueueEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(queues: List<QueueEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertOperators(operators: List<OperatorEntity>)
}

@Dao
interface SyncMetaDao {
    @Query("SELECT * FROM sync_meta WHERE key = 'singleton'")
    fun observe(): Flow<SyncMetaEntity?>

    @Query("SELECT * FROM sync_meta WHERE key = 'singleton'")
    suspend fun getOnce(): SyncMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(meta: SyncMetaEntity)
}

@Dao
interface AddressDao {
    @Query("SELECT * FROM addresses ORDER BY sortOrder ASC, label ASC")
    fun observeAll(): Flow<List<AddressEntity>>

    @Query("SELECT * FROM addresses WHERE id = :id LIMIT 1")
    suspend fun get(id: String): AddressEntity?

    @Query("SELECT * FROM addresses ORDER BY sortOrder ASC LIMIT 1")
    suspend fun first(): AddressEntity?

    @Query("SELECT COALESCE(MAX(sortOrder), -1) FROM addresses")
    suspend fun maxOrder(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(address: AddressEntity)

    @Query("DELETE FROM addresses WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE addresses SET label = :label WHERE id = :id")
    suspend fun rename(id: String, label: String)
}
