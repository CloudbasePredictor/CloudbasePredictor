package com.cloudbasepredictor.web.map

import kotlinx.coroutines.flow.emptyFlow
import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.data.launch.LoadedLaunchSites
import com.cloudbasepredictor.data.map.MapCameraPosition
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.web.i18n.englishWebStrings
import kotlinx.browser.document
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.w3c.dom.HTMLDivElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class WebLaunchSelectionTest {
    @Test
    fun aReturnDuringAnIncompleteMapLoadRetriesTheCurrentBounds() = runTest {
        val finish = CompletableDeferred<Unit>()
        val networkReturns = MutableStateFlow(0)
        val bounds = LaunchSiteBounds(north = 48.0, south = 46.0, west = 10.0, east = 12.0)
        val requests = mutableListOf<LaunchSiteBounds>()
        val shown = mutableListOf<List<ParaglidingLaunchSite>>()
        val repository = object : LaunchSiteRepository {
            override fun translations(language: String) = emptyFlow<Nothing>()
            override suspend fun getLaunchSites(bounds: LaunchSiteBounds) = loadLaunchSites(bounds).sites

            override suspend fun loadLaunchSites(bounds: LaunchSiteBounds): LoadedLaunchSites {
                requests += bounds
                if (requests.size == 1) {
                    finish.await()
                    return LoadedLaunchSites(emptyList(), isComplete = false)
                }
                return LoadedLaunchSites(listOf(site), isComplete = true)
            }
        }

        backgroundScope.launch { repository.showLaunchSites(bounds, networkReturns) { shown += it } }
        runCurrent()
        networkReturns.value++
        finish.complete(Unit)
        runCurrent()

        assertEquals(listOf(bounds, bounds), requests)
        assertEquals(listOf(emptyList(), listOf(site)), shown)
        networkReturns.value++
        runCurrent()
        assertEquals(2, requests.size)
    }

    @Test
    fun aMergedFavoriteKeepsItsNameAcrossRendersOfTheCard() {
        val root = document.createElement("div") as HTMLDivElement
        val card = WebMapSelectionCard(englishWebStrings) { _, _ -> }
        card.build(root, onConfirm = {}, onClose = {})
        val state = WebMapRenderState(
            initialCamera = MapCameraPosition(site.latitude, site.longitude, 12.0),
            layer = MapLayerPreference.OPENFREEMAP,
            markers = emptyList(),
            selectedLaunchSite = site,
            launchFavoriteName = "Weekend launch",
        )

        repeat(2) {
            card.showSelection(state)
            assertEquals("Weekend launch", root.querySelector(".cloudbase-map-selection-label")?.textContent)
            assertTrue(site.name in root.textContent.orEmpty())
        }
    }

    @Test
    fun followingTheSearchFlightLetsThePendingSearchOpenTheLaunch() = runTest {
        val center = PlaceLocation(site.latitude + 0.00005, site.longitude)
        assertEquals(listOf(site.toPlaceLocation()), finishSearchAfterRouteChange(center))
    }

    @Test
    fun followingTheMapElsewhereCancelsThePendingSearch() = runTest {
        val elsewhere = PlaceLocation(48.0, 11.0)
        assertTrue(finishSearchAfterRouteChange(elsewhere).isEmpty())
    }

    @Test
    fun openingAnAddressEvenNearTheLaunchCancelsThePendingSearch() = runTest {
        assertTrue(finishSearchAfterRouteChange(site.toPlaceLocation(), byAddress = true).isEmpty())
    }

    @Test
    fun explicitlyOpeningAnotherForecastNearTheLaunchCancelsThePendingSearch() = runTest {
        assertTrue(finishSearchAfterRouteChange(site.toPlaceLocation(), explicitOpening = true).isEmpty())
    }

    private fun TestScope.finishSearchAfterRouteChange(
        destination: PlaceLocation,
        byAddress: Boolean = false,
        explicitOpening: Boolean = false,
    ): List<PlaceLocation> {
        val frames = BroadcastFrameClock()
        val recomposer = Recomposer(backgroundScope.coroutineContext + frames)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler) + frames, CoroutineStart.UNDISPATCHED) {
            recomposer.runRecomposeAndApplyChanges()
        }
        val route = mutableStateOf(PlaceLocation(47.0, 11.0))
        val addressOpens = mutableStateOf(0)
        val forecastOpenings = mutableStateOf(0)
        val pendingSearch = mutableStateOf<Job?>(null)
        val composition = Composition(NoNodes, recomposer)
        lateinit var searchScope: CoroutineScope
        val tile = CompletableDeferred<Unit>()
        val opened = mutableListOf<PlaceLocation>()
        try {
            composition.setContent {
                searchScope = rememberMapSearchScope(
                    addressOpens.value,
                    forecastOpenings.value,
                    route.value,
                    site.toPlaceLocation(),
                    pendingSearch.value,
                )
            }
            pendingSearch.value = searchScope.launch {
                tile.await()
                opened += site.toPlaceLocation()
            }
            runCurrent()

            route.value = destination
            if (byAddress) addressOpens.value++
            if (explicitOpening) forecastOpenings.value++
            Snapshot.sendApplyNotifications()
            runCurrent()
            frames.sendFrame(0L)
            runCurrent()
            tile.complete(Unit)
            runCurrent()

            return opened
        } finally {
            composition.dispose()
        }
    }

    private object NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    private val site = ParaglidingLaunchSite("brauneck", "Brauneck Süd", latitude = 47.66, longitude = 11.52)
}
