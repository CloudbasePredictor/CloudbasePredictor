package com.cloudbasepredictor.di

import android.content.Context
import androidx.lifecycle.ViewModel
import com.cloudbasepredictor.data.datasource.DataSourceRepository
import com.cloudbasepredictor.data.forecast.ForecastCacheMaintenance
import com.cloudbasepredictor.data.forecast.ForecastModelRepository
import com.cloudbasepredictor.data.local.DatabaseErrorManager
import com.cloudbasepredictor.data.local.LegacyDatabaseCleanup
import com.cloudbasepredictor.data.map.MapStartupRepository
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.place.SharedFavoritesInbox
import com.cloudbasepredictor.data.remote.OpenMeteoRemoteDataSource
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.theme.ThemeRepository
import com.cloudbasepredictor.data.units.UnitSettingsRepository
import com.cloudbasepredictor.ui.panes.PanePreferences
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.DependencyGraph
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metrox.viewmodel.ManualViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.MetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.ViewModelAssistedFactory
import dev.zacsweers.metrox.viewmodel.ViewModelGraph
import kotlin.reflect.KClass

@DependencyGraph(
    scope = AppScope::class,
    bindingContainers = [
        DatabaseModule::class,
        DispatcherModule::class,
        ForecastModule::class,
        NetworkModule::class,
        RepositoryModule::class,
    ],
)
interface AppGraph : ViewModelGraph {
    val dataSourceRepository: DataSourceRepository
    val databaseErrorManager: DatabaseErrorManager
    val forecastCacheMaintenance: ForecastCacheMaintenance
    val forecastModelRepository: ForecastModelRepository
    val legacyDatabaseCleanup: LegacyDatabaseCleanup
    val mapStartupRepository: MapStartupRepository
    val openMeteoRemoteDataSource: OpenMeteoRemoteDataSource
    val panePreferences: PanePreferences
    val placeRepository: PlaceRepository
    val placeSearch: PlaceSearch
    val sharedFavoritesInbox: SharedFavoritesInbox
    val themeRepository: ThemeRepository
    val unitSettingsRepository: UnitSettingsRepository

    @DependencyGraph.Factory
    fun interface Factory {
        fun create(@Provides context: Context): AppGraph
    }
}

@Inject
@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class CloudbaseViewModelFactory(
    override val viewModelProviders: Map<KClass<out ViewModel>, () -> ViewModel>,
    override val assistedFactoryProviders:
        Map<KClass<out ViewModel>, () -> ViewModelAssistedFactory>,
    override val manualAssistedFactoryProviders:
        Map<KClass<out ManualViewModelAssistedFactory>, () -> ManualViewModelAssistedFactory>,
) : MetroViewModelFactory()
