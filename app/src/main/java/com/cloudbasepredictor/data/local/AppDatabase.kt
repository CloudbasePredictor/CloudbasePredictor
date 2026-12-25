package com.cloudbasepredictor.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SavedPlaceEntity::class,
        CachedForecastEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun savedPlaceDao(): SavedPlaceDao
    abstract fun forecastCacheDao(): ForecastCacheDao

    companion object {
        /** A plain SQLite file; releases up to 1.9.2 used an encrypted `cloudbase_predictor.db`. */
        const val DATABASE_NAME = "cloudbase.db"
    }
}
