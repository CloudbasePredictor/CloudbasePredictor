package com.cloudbasepredictor.di

import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import com.cloudbasepredictor.data.forecast.ForecastCacheStore
import com.cloudbasepredictor.data.local.ALL_MIGRATIONS
import com.cloudbasepredictor.data.local.AppDatabase
import com.cloudbasepredictor.data.local.BeforeOpenHelperFactory
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.local.ForecastCacheDao
import com.cloudbasepredictor.data.local.RoomForecastCacheStore
import com.cloudbasepredictor.data.local.SavedPlaceDao
import com.cloudbasepredictor.data.map.MapCameraPersistenceContract
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.data.map.SharedPreferencesMapCameraStore
import com.cloudbasepredictor.data.place.FavoritePlacesBackupContract
import com.cloudbasepredictor.data.place.FavoritePlacesBackupStore
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.data.storage.SharedPreferencesKeyValueStorage
import com.cloudbasepredictor.ui.panes.PanePreferences
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.Qualifier
import dev.zacsweers.metro.SingleIn

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class FavoritePlacesBackupPreferences

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DatabaseHealthPreferences

@BindingContainer
object DatabaseModule {

    @Provides
    @SingleIn(AppScope::class)
    fun provideAppDatabase(
        context: Context,
        databaseErrorManager: DatabaseErrorManager,
    ): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            AppDatabase.DATABASE_NAME,
        )
            .openHelperFactory(
                BeforeOpenHelperFactory(FrameworkSQLiteOpenHelperFactory(), databaseErrorManager::applyPendingReset),
            )
            .addMigrations(*ALL_MIGRATIONS)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    @Provides
    fun provideSavedPlaceDao(
        appDatabase: AppDatabase,
    ): SavedPlaceDao = appDatabase.savedPlaceDao()

    @Provides
    fun provideForecastCacheDao(
        appDatabase: AppDatabase,
    ): ForecastCacheDao = appDatabase.forecastCacheDao()

    @Provides
    @SingleIn(AppScope::class)
    fun provideForecastCacheStore(
        forecastCacheDao: ForecastCacheDao,
    ): ForecastCacheStore = RoomForecastCacheStore(forecastCacheDao)

    @Provides
    @SingleIn(AppScope::class)
    fun provideSharedPreferences(
        context: Context,
    ): SharedPreferences =
        context.getSharedPreferences("cloudbase_prefs", Context.MODE_PRIVATE)

    @Provides
    @SingleIn(AppScope::class)
    fun provideKeyValueStorage(
        sharedPreferences: SharedPreferences,
    ): KeyValueStorage = SharedPreferencesKeyValueStorage(sharedPreferences)

    @Provides
    @SingleIn(AppScope::class)
    fun providePanePreferences(storage: KeyValueStorage): PanePreferences = PanePreferences(storage)

    @Provides
    @SingleIn(AppScope::class)
    fun provideUserPreferences(
        storage: KeyValueStorage,
        backupStore: FavoritePlacesBackupStore,
    ): UserPreferences = UserPreferences(storage, backupStore)

    @Provides
    @SingleIn(AppScope::class)
    @FavoritePlacesBackupPreferences
    fun provideFavoritePlacesBackupPreferences(
        context: Context,
    ): SharedPreferences =
        context.getSharedPreferences(FavoritePlacesBackupContract.PREFS_NAME, Context.MODE_PRIVATE)

    @Provides
    @SingleIn(AppScope::class)
    @DatabaseHealthPreferences
    fun provideDatabaseHealthPreferences(
        context: Context,
    ): SharedPreferences =
        context.getSharedPreferences(DatabaseErrorManager.PREFS_NAME, Context.MODE_PRIVATE)

    @Provides
    @SingleIn(AppScope::class)
    fun provideMapCameraStore(
        context: Context,
    ): MapCameraStore = SharedPreferencesMapCameraStore(
        context.getSharedPreferences(MapCameraPersistenceContract.PREFERENCES_NAME, Context.MODE_PRIVATE),
    )
}
