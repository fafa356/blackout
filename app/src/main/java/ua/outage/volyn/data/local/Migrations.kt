package ua.outage.volyn.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import ua.outage.volyn.data.remote.OFFICIAL_FORM_SOURCE_NAME

/** v1 -> v2: store official publication markers used for staleness detection. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sync_meta ADD COLUMN officialPublishedAt INTEGER")
        db.execSQL("ALTER TABLE sync_meta ADD COLUMN officialImageUrl TEXT")
        db.execSQL("ALTER TABLE sync_meta ADD COLUMN lastMatchedOfficialAt INTEGER")
    }
}

/** v2 -> v3: official form metadata and the verified address profile. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sync_meta ADD COLUMN formPublishedAt INTEGER")
        db.execSQL("ALTER TABLE sync_meta ADD COLUMN formLastMatchedAt INTEGER")
        db.execSQL("ALTER TABLE sync_meta ADD COLUMN addressStatus TEXT")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS address_profile (
                `key` TEXT NOT NULL PRIMARY KEY,
                city TEXT NOT NULL,
                street TEXT NOT NULL,
                house TEXT NOT NULL,
                queueId TEXT,
                gpvQueueCode TEXT,
                isExempt INTEGER NOT NULL,
                verifiedAt INTEGER NOT NULL
            )
            """.trimIndent(),
        )
    }
}

/** Recovers the FORM source for v3 days written by the official parser. */
internal const val LEGACY_FORM_SOURCE_SQL =
    "UPDATE `days` SET `source` = 'FORM' WHERE `sourceName` = '$OFFICIAL_FORM_SOURCE_NAME'"

/** v3 -> v4: multiple named addresses and per-day data source. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `addresses` (
                `id` TEXT NOT NULL,
                `label` TEXT NOT NULL,
                `city` TEXT NOT NULL,
                `street` TEXT NOT NULL,
                `house` TEXT NOT NULL,
                `queueId` TEXT,
                `gpvQueueCode` TEXT,
                `isExempt` INTEGER NOT NULL,
                `verifiedAt` INTEGER NOT NULL,
                `sortOrder` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO `addresses`
            (`id`, `label`, `city`, `street`, `house`, `queueId`, `gpvQueueCode`, `isExempt`, `verifiedAt`, `sortOrder`)
            SELECT 'legacy', street, city, street, house, queueId, gpvQueueCode, isExempt, verifiedAt, 0
            FROM `address_profile`
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE `address_profile`")
        db.execSQL("ALTER TABLE `days` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'PROXY'")
        // v3 days from the official form carry this sourceName; without this the
        // proxy would overwrite them on the first sync after the upgrade and
        // emit a false "schedule changed" notification.
        db.execSQL(LEGACY_FORM_SOURCE_SQL)
    }
}
