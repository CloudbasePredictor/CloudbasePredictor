package com.cloudbasepredictor.di

import com.cloudbasepredictor.data.forecast.StuveHourStore
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.ui.screens.forecast.TerrainMessages
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** What the app remembers of places that need not be favorites. */
@BindingContainer
object PlacesModule {
    @Provides
    @SingleIn(AppScope::class)
    fun provideRecentPlacesStore(storage: KeyValueStorage): RecentPlacesStore =
        RecentPlacesStore(storage, System::currentTimeMillis)

    @Provides
    @SingleIn(AppScope::class)
    fun provideStuveHourStore(storage: KeyValueStorage): StuveHourStore = StuveHourStore(storage)

    @Provides
    @SingleIn(AppScope::class)
    fun provideLaunchTextTranslationStore(storage: KeyValueStorage): LaunchTextTranslationStore =
        LaunchTextTranslationStore(storage)

    @Provides
    @SingleIn(AppScope::class)
    fun provideTerrainMessages(): TerrainMessages = TerrainMessages()
}
