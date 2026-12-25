package com.cloudbasepredictor.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `paragliding_launch_sites` (
                `id` TEXT NOT NULL,
                `name` TEXT NOT NULL,
                `latitude` REAL NOT NULL,
                `longitude` REAL NOT NULL,
                `altitudeMeters` INTEGER,
                `countryCode` TEXT,
                `description` TEXT,
                `flightRules` TEXT,
                `access` TEXT,
                `comments` TEXT,
                `weather` TEXT,
                `lastEdit` TEXT,
                `link` TEXT,
                `orientationsJson` TEXT NOT NULL,
                `activitiesJson` TEXT NOT NULL,
                `landingName` TEXT,
                `landingLatitude` REAL,
                `landingLongitude` REAL,
                `fetchedAtMillis` INTEGER NOT NULL,
                PRIMARY KEY(`id`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_paragliding_launch_sites_latitude_longitude`
            ON `paragliding_launch_sites` (`latitude`, `longitude`)
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `paragliding_launch_bounds_cache` (
                `boundsKey` TEXT NOT NULL,
                `south` REAL NOT NULL,
                `west` REAL NOT NULL,
                `north` REAL NOT NULL,
                `east` REAL NOT NULL,
                `fetchedAtMillis` INTEGER NOT NULL,
                PRIMARY KEY(`boundsKey`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `paragliding_launch_bounds_sites` (
                `boundsKey` TEXT NOT NULL,
                `siteId` TEXT NOT NULL,
                PRIMARY KEY(`boundsKey`, `siteId`)
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE INDEX IF NOT EXISTS `index_paragliding_launch_bounds_sites_siteId`
            ON `paragliding_launch_bounds_sites` (`siteId`)
            """.trimIndent()
        )
    }
}

/** Drops the launch-site cache of the former live ParaglidingEarth client; the snapshot replaced it. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `paragliding_launch_bounds_sites`")
        db.execSQL("DROP TABLE IF EXISTS `paragliding_launch_bounds_cache`")
        db.execSQL("DROP TABLE IF EXISTS `paragliding_launch_sites`")
    }
}

/** Adds the model run of a saved forecast; forecasts saved before have none. */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `forecast_cache` ADD COLUMN `modelRunModel` TEXT")
        db.execSQL("ALTER TABLE `forecast_cache` ADD COLUMN `modelRunInitialisedAtMillis` INTEGER")
        db.execSQL("ALTER TABLE `forecast_cache` ADD COLUMN `modelRunAvailableAtMillis` INTEGER")
        db.execSQL("ALTER TABLE `forecast_cache` ADD COLUMN `modelRunUpdateIntervalMillis` INTEGER")
    }
}

/** Adds the days of a saved forecast for the list of places; they are calculated again for older rows. */
val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `forecast_cache` ADD COLUMN `summaryJson` TEXT")
    }
}

/** Every migration, in order; the database builder and the migration test both use this list. */
val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
