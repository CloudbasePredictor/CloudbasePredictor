package com.cloudbasepredictor.ui.navigation

import android.content.res.Resources
import androidx.appcompat.app.AppCompatDelegate
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.language.apply
import com.cloudbasepredictor.data.language.current
import com.cloudbasepredictor.model.LaunchSiteText
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.model.LaunchTextTranslation
import androidx.activity.ComponentActivity
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.launch.LaunchTextTranslationStore
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapCameraStore
import com.cloudbasepredictor.data.network.NetworkConnection
import com.cloudbasepredictor.data.place.DeviceLocationState
import com.cloudbasepredictor.data.place.PlaceRepository
import com.cloudbasepredictor.data.place.RecentPlacesStore
import com.cloudbasepredictor.data.place.SharedFavoritesInbox
import com.cloudbasepredictor.data.preferences.UserPreferences
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.SearchOrigin
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.screens.map.MapRoute
import com.cloudbasepredictor.ui.screens.map.MapViewModel
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** On a phone the map and the forecast are pages: the map button of the forecast shows its place on the map. */
@RunWith(AndroidJUnit4::class)
class MapOfForecastTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val viewModelStore = ViewModelStore()
    private val cameraStore = CameraStore(FIJI)
    private val preferences = UserPreferences(InMemoryKeyValueStorage())
    private val translationRequests = mutableListOf<String>()
    private val catalog = MutableStateFlow<LaunchTextCatalog?>(null)
    private lateinit var viewModel: MapViewModel
    private lateinit var navController: NavHostController
    private var map: MapDestinationState? = null

    @After
    fun clearViewModel() = composeRule.runOnUiThread { viewModelStore.clear() }

    @Test
    fun mapButton_showsTheFavoriteOfTheForecast_withItsCard() {
        show()
        openForecast(PlaceLocation.fromSavedPlace(BRAUNECK))

        composeRule.onNodeWithText(OPEN_MAP).performClick()

        onCard(BRAUNECK.name)
        assertEquals(MapCameraPosition(BRAUNECK.latitude, BRAUNECK.longitude, zoom = 12.0), cameraWhenItLeaves())
    }

    @Test
    fun back_leavesTheMapAsItWas() {
        show()
        openForecast(PlaceLocation.fromSavedPlace(BRAUNECK))

        composeRule.runOnIdle { navController.popBackStack() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD).assertDoesNotExist()
        assertEquals(FIJI, cameraWhenItLeaves())
    }

    @Test
    fun mapButton_doesNotMoveTheMap_whereThePlaceIsSelectedAndVisible() {
        show()
        composeRule.runOnIdle { viewModel.selectPoint(-16.8, 179.9) }
        openForecast(PlaceLocation(-16.8, 179.9))

        composeRule.onNodeWithText(OPEN_MAP).performClick()

        onCard("-16.8000, 179.9000")
        assertEquals(FIJI, cameraWhenItLeaves())
    }

    @Test
    fun chosenAppLanguageReachesTheCardAndHiddenLaunchSitesRequestNothing() {
        val system = Resources.getSystem().configuration.locales[0].language
        val chosen = if (system == "de") AppLanguage.FRENCH else AppLanguage.GERMAN
        val (delegate, old) = composeRule.runOnUiThread {
            composeRule.activity.setTheme(R.style.Theme_CloudbasePredictor)
            val delegate = AppCompatDelegate.create(composeRule.activity, null).apply { onCreate(null) }
            (delegate to AppLanguage.current()).also { AppLanguage.apply(chosen) }
        }
        try {
            preferences.setShowLaunchSites(false)
            show()
            composeRule.runOnIdle {
                assertEquals(chosen, AppLanguage.current())
                assertEquals(emptyList<String>(), translationRequests)
                preferences.setShowLaunchSites(true)
                viewModel.selectLaunchSite(TAVEUNI)
            }
            onCard(TAVEUNI.name)
            val button = composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_TRANSLATION_BUTTON)
            button.assertDoesNotExist()
            composeRule.runOnIdle {
                val language = translationRequests.single()
                val translation = LaunchTextTranslation("Translation in $language", false, language)
                catalog.value = LaunchTextCatalog(language, mapOf(language to mapOf("description" to translation)))
            }
            button.performClick()
            onCard("Translation in ${chosen.languageTag}")
            composeRule.runOnIdle { assertEquals(listOf(chosen.languageTag), translationRequests) }
        } finally {
            composeRule.runOnUiThread {
                AppLanguage.apply(old)
                delegate.onDestroy()
            }
        }
    }

    @Test
    fun mapButton_movesTheMapOnlyOnce() {
        show()
        openForecast(PlaceLocation.fromSavedPlace(BRAUNECK))
        composeRule.onNodeWithText(OPEN_MAP).performClick()
        onCard(BRAUNECK.name)
        composeRule.runOnIdle { viewModel.clearSelection() }

        openForecast(PlaceLocation(-16.8, 179.9))
        composeRule.runOnIdle { navController.popBackStack() }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD).assertDoesNotExist()
    }

    private fun show() {
        composeRule.runOnUiThread { viewModel = createViewModel().also { viewModelStore.put("map", it) } }
        composeRule.setContent {
            val controller = rememberNavController().also { navController = it }
            CloudbasePredictorTheme {
                CloudbaseNavGraph(
                    navController = controller,
                    mapDestination = { state ->
                        map = state
                        CompositionLocalProvider(LocalInspectionMode provides true) {
                            MapRoute(
                                onOpenForecast = state.onOpenForecast,
                                onOpenSettings = state.onOpenSettings,
                                onFavoritesClick = state.onFavoritesClick,
                                placeToShow = state.placeToShow,
                                onPlaceShown = state.onPlaceShown,
                                viewModel = viewModel,
                            )
                        }
                    },
                    forecastDestination = { state -> Button(onClick = state.onOpenMap) { Text(OPEN_MAP) } },
                    favoritesDialogs = {},
                )
            }
        }
    }

    /** As the list of favorites does: without the map knowing the place. */
    private fun openForecast(place: PlaceLocation) {
        composeRule.waitForIdle()
        composeRule.runOnIdle { checkNotNull(map).onOpenForecast(place) }
        composeRule.onNodeWithText(OPEN_MAP).assertIsDisplayed()
    }

    private fun onCard(name: String) {
        composeRule.onNode(hasText(name) and hasAnyAncestor(hasTestTag(MapTestTags.SELECTION_CARD))).assertIsDisplayed()
    }

    /** The map saves its camera when another page covers it. */
    private fun cameraWhenItLeaves(): MapCameraPosition? {
        cameraStore.position = null
        openForecast(PlaceLocation(0.0, 0.0))
        composeRule.waitForIdle()
        return cameraStore.position
    }

    private fun createViewModel() = MapViewModel(
        placeRepository = object : PlaceRepository {
            override fun observeFavoritePlaces() = flowOf(listOf(BRAUNECK))
            override suspend fun saveFavoritePlace(place: SavedPlace) = true
            override suspend fun deleteFavorite(placeId: String) = true
        },
        userPreferences = preferences,
        launchSiteRepository = object : LaunchSiteRepository {
            override fun translations(language: String): Flow<LaunchTextCatalog> {
                translationRequests += language
                return catalog.filterNotNull()
            }
            override suspend fun getLaunchSites(bounds: LaunchSiteBounds) = emptyList<ParaglidingLaunchSite>()
        },
        mapCameraStore = cameraStore,
        sharedFavoritesInbox = SharedFavoritesInbox(),
        recentPlacesStore = RecentPlacesStore(InMemoryKeyValueStorage()) { 1_000L },
        launchTextTranslations = LaunchTextTranslationStore(InMemoryKeyValueStorage()),
        deviceLocationState = DeviceLocationState(),
        networkConnection = NetworkConnection { flowOf(true) },
        placeSearch = object : PlaceSearch {
            override fun results(queries: Flow<String>, origin: () -> SearchOrigin?) = emptyFlow<PlaceSearchState>()
        },
    )

    private class CameraStore(var position: MapCameraPosition?) : MapCameraStore {
        override fun read() = position
        override fun write(position: MapCameraPosition) {
            this.position = position
        }
        override fun clear() {
            position = null
        }
    }

    private companion object {
        const val OPEN_MAP = "Open map"
        val FIJI = MapCameraPosition(latitude = -16.85, longitude = 179.95, zoom = 9.0)
        val BRAUNECK = SavedPlace.fromCoordinates(47.6634, 11.5233).copy(name = "Brauneck", isFavorite = true)
        val TAVEUNI = ParaglidingLaunchSite(
            id = "taveuni", name = "Taveuni", latitude = -16.83, longitude = 179.97,
            texts = listOf(LaunchSiteText(LaunchSiteTopic.DESCRIPTION, "Source", "ja", "Original", id = "description")),
        )
    }
}
