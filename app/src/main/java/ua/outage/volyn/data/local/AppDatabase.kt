package ua.outage.volyn.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import ua.outage.volyn.data.local.dao.AddressDao
import ua.outage.volyn.data.local.dao.QueueDao
import ua.outage.volyn.data.local.dao.ScheduleDao
import ua.outage.volyn.data.local.dao.SyncMetaDao
import ua.outage.volyn.data.local.entities.AddressEntity
import ua.outage.volyn.data.local.entities.DayScheduleEntity
import ua.outage.volyn.data.local.entities.OperatorEntity
import ua.outage.volyn.data.local.entities.OutageIntervalEntity
import ua.outage.volyn.data.local.entities.QueueEntity
import ua.outage.volyn.data.local.entities.SyncMetaEntity

@Database(
    entities = [
        OperatorEntity::class,
        QueueEntity::class,
        DayScheduleEntity::class,
        OutageIntervalEntity::class,
        SyncMetaEntity::class,
        AddressEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun scheduleDao(): ScheduleDao
    abstract fun queueDao(): QueueDao
    abstract fun syncMetaDao(): SyncMetaDao
    abstract fun addressDao(): AddressDao

    companion object {
        val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
    }
}
