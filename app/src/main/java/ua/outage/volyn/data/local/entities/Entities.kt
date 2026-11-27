package ua.outage.volyn.data.local.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "operators")
data class OperatorEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int = 0,
)

@Entity(tableName = "queues")
data class QueueEntity(
    @PrimaryKey val id: String,
    val operatorId: String,
    val code: String,
    val localityName: String,
)

@Entity(tableName = "days", primaryKeys = ["day", "queueId"])
data class DayScheduleEntity(
    val day: String,
    val queueId: String,
    val status: String,
    val sourceUpdatedAt: Long?,
    val fetchedAt: Long,
    val sourceName: String,
    val imageUrl: String?,
    val hash: String,
    val source: String = "PROXY",
)

@Entity(
    tableName = "intervals",
    foreignKeys = [
        ForeignKey(
            entity = DayScheduleEntity::class,
            parentColumns = ["day", "queueId"],
            childColumns = ["dayKey", "queueId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("dayKey", "queueId")],
)
data class OutageIntervalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dayKey: String,
    val queueId: String,
    val startMin: Int,
    val endMin: Int,
    val kind: String,
)

@Entity(tableName = "addresses")
data class AddressEntity(
    @PrimaryKey val id: String,
    val label: String,
    val city: String,
    val street: String,
    val house: String,
    val queueId: String?,
    val gpvQueueCode: String?,
    val isExempt: Boolean,
    val verifiedAt: Long,
    val sortOrder: Int,
)

@Entity(tableName = "sync_meta")
data class SyncMetaEntity(
    @PrimaryKey val key: String = "singleton",
    val lastFetchedAt: Long?,
    val lastSuccessfulAt: Long?,
    val sourceStatus: String,
    val consecutiveFailures: Int,
    val schemaVersion: Int?,
    val officialPublishedAt: Long? = null,
    val officialImageUrl: String? = null,
    val lastMatchedOfficialAt: Long? = null,
    val formPublishedAt: Long? = null,
    val formLastMatchedAt: Long? = null,
    val addressStatus: String? = null,
)
