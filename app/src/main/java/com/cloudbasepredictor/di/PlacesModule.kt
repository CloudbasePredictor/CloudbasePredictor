package com.cloudbasepredictor.di

import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.storage.KeyValueStorage
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/** The places of the sheets of the map that are not favorites. */
@BindingContainer
object PlacesModule {
    @Provides
    @SingleIn(AppScope::class)
    fun provideRecentPlacesStore(storage: KeyValueStorage): RecentPlacesStore =
        RecentPlacesStore(storage, System::currentTimeMillis)
}
