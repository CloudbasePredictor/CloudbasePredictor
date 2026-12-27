package com.cloudbasepredictor.ui.screens.map

import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testutil.ShellInput
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.maplibre.android.maps.MapView
import org.maplibre.compose.camera.CameraPosition
import org.maplibre.compose.camera.rememberCameraState
import org.maplibre.spatialk.geojson.Position
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

class MapScreenTest {
    /** The v2 rule, for the location provider resumes from its own thread, see [MapLocationPermissionTest]. */
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun mapScreen_showsFavoritesButtonWhenNoFavoritesExist() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                MapScreen(
                    uiState = MapUiState(),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag(MapTestTags.FAVORITES_CHIP).assertIsDisplayed()
    }

    @Test
    fun mapScreen_showsCurrentLocationButton() {
        composeRule.setContent {
            CloudbasePredictorTheme {
                MapScreen(
                    uiState = MapUiState(),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag(MapTestTags.NEAR_ME_BUTTON).assertIsDisplayed()
    }

    /**
     * + goes one whole level in around the middle of the map and turns off at the closest level; − goes back
     * out and turns + on again.
     */
    @Test
    fun zoomButtons_stepAroundTheMiddle_andTurnOffAtTheLimit() {
        val start = MapCameraData(latitude = 47.6631, longitude = 11.5217, zoom = MAP_ZOOM_LIMITS.max - 1)
        val view = AtomicReference<DoubleArray>()
        composeRule.setContent {
            CloudbasePredictorTheme {
                MapScreen(
                    uiState = MapUiState(initialCamera = start),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                    onVisibleBoundsChanged = { north, south, west, east, zoom ->
                        view.set(doubleArrayOf((north + south) / 2, (west + east) / 2, zoom))
                    },
                )
            }
        }
        fun waitForZoom(zoom: Double) = composeRule.waitUntil(timeoutMillis = MAP_INTERACTION_TIMEOUT_MILLIS) {
            view.get()?.let { abs(it[2] - zoom) < ZOOM_EPSILON } == true
        }

        composeRule.onNodeWithTag(MapTestTags.ZOOM_IN_BUTTON).assertIsEnabled().performClick()
        waitForZoom(MAP_ZOOM_LIMITS.max)
        composeRule.onNodeWithTag(MapTestTags.ZOOM_IN_BUTTON).assertIsNotEnabled()
        val (latitude, longitude) = view.get().let { it[0] to it[1] }
        assertEquals(start.latitude, latitude, CENTER_EPSILON_DEGREES)
        assertEquals(start.longitude, longitude, CENTER_EPSILON_DEGREES)
        // The map itself goes no closer either: + did not turn off before its limit.
        pinchMap(PINCH_IN_RATIO)
        assertEquals(MAP_ZOOM_LIMITS.max, view.get()[2], ZOOM_EPSILON)

        composeRule.onNodeWithTag(MapTestTags.ZOOM_OUT_BUTTON).assertIsEnabled().performClick()
        waitForZoom(MAP_ZOOM_LIMITS.max - 1)
        composeRule.onNodeWithTag(MapTestTags.ZOOM_IN_BUTTON).assertIsEnabled()
    }

    /** − turns off where the map stops zooming out, the world as high as the map, not before and not after. */
    @Test
    fun zoomOut_turnsOffWhereTheMapStops() {
        val start = MapCameraData(latitude = 47.66, longitude = 11.52, zoom = 3.0)
        val view = AtomicReference<Double>()
        composeRule.setContent {
            CloudbasePredictorTheme {
                MapScreen(
                    uiState = MapUiState(initialCamera = start),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                    onVisibleBoundsChanged = { _, _, _, _, zoom -> view.set(zoom) },
                )
            }
        }
        val zoomOut = composeRule.onNodeWithTag(MapTestTags.ZOOM_OUT_BUTTON)
        fun isOff() = zoomOut.fetchSemanticsNode().config.contains(SemanticsProperties.Disabled)
        composeRule.waitUntil(timeoutMillis = MAP_INTERACTION_TIMEOUT_MILLIS) { view.get() != null }
        repeat(MAX_ZOOM_OUT_STEPS) {
            if (isOff()) return@repeat
            val before = view.get()
            zoomOut.performClick()
            composeRule.waitUntil(timeoutMillis = MAP_INTERACTION_TIMEOUT_MILLIS) {
                view.get() != before || isOff()
            }
            composeRule.waitForIdle()
        }
        assertTrue("− is still on at zoom ${view.get()}", isOff())
        val floor = view.get()
        // A tap on the off button moves nothing.
        zoomOut.performClick()
        composeRule.waitForIdle()
        Thread.sleep(MAP_SETTLE_MILLIS)
        assertEquals(floor, view.get(), ZOOM_EPSILON)
        // Nor does a pinch: − did not turn off before the map stops.
        pinchMap(PINCH_OUT_RATIO)
        assertEquals(floor, view.get(), ZOOM_EPSILON)
    }

    /** Pinches the middle of the map, the fingers ending [ratio] times as far apart, and lets it settle. */
    private fun pinchMap(ratio: Float) {
        composeRule.onNodeWithTag(MapTestTags.MAP_CONTENT).performTouchInput {
            val startHalfSpan = width / PINCH_START_SPAN_DIVISOR
            val endHalfSpan = startHalfSpan * ratio
            pinch(
                start0 = Offset(centerX - startHalfSpan, centerY),
                end0 = Offset(centerX - endHalfSpan, centerY),
                start1 = Offset(centerX + startHalfSpan, centerY),
                end1 = Offset(centerX + endHalfSpan, centerY),
                durationMillis = PINCH_MILLIS,
            )
        }
        composeRule.waitForIdle()
        Thread.sleep(MAP_SETTLE_MILLIS)
    }

    @Test
    fun favoritesDialogs_openAtStart_butNotAfterTheUserWentOn() {
        val favorites = mutableStateOf(emptyList<SavedPlace>())
        val isStartOver = mutableStateOf(true)
        composeRule.setContent {
            CloudbasePredictorTheme {
                val dialogs = remember(isStartOver.value) {
                    FavoritesDialogsState().apply { if (isStartOver.value) endStart() }
                }
                FavoritesDialogs(
                    state = dialogs,
                    favorites = favorites.value,
                    opensAtStart = true,
                    onPlaceClick = {},
                    onManualFavoriteSave = {},
                )
            }
        }
        favorites.value = favoritePlaces
        composeRule.onNodeWithTag(MapTestTags.FAVORITES_DIALOG).assertDoesNotExist()

        isStartOver.value = false

        composeRule.onNodeWithTag(MapTestTags.FAVORITES_DIALOG).assertIsDisplayed()
    }

    @Test
    fun mapScreen_selectedPlaceCloseButtonDismissesSelection() {
        var dismissed = false

        composeRule.setContent {
            CloudbasePredictorTheme {
                MapScreen(
                    uiState = MapUiState(selectedPlace = favoritePlaces.first()),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onDismissSelection = { dismissed = true },
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithTag(MapTestTags.SELECTION_CARD_CLOSE_BUTTON)
            .assertIsDisplayed()
            .performClick()

        composeRule.runOnIdle {
            assertTrue(dismissed)
        }
    }

    @Test
    fun mapScreen_selectedPlaceHasOneCloseAndShowsTheForecast() {
        var opened = false

        composeRule.setContent {
            CloudbasePredictorTheme {
                MapScreen(
                    uiState = MapUiState(selectedPlace = favoritePlaces.first()),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = { opened = true },
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }

        val activity = composeRule.activity
        composeRule.onAllNodesWithText(activity.getString(R.string.action_close)).assertCountEquals(1)
        composeRule.onNodeWithText(activity.getString(R.string.action_show_forecast))
            .assertIsDisplayed()
            .performClick()

        composeRule.runOnIdle {
            assertTrue(opened)
        }
    }

    @Test
    fun mapScreen_tappedPointShowsItsCoordinatesOnce() {
        val point = SavedPlace.fromCoordinates(latitude = 47.65981, longitude = 11.57612)

        composeRule.setContent {
            CloudbasePredictorTheme {
                MapScreen(
                    uiState = MapUiState(selectedPlace = point),
                    onMapTapped = { _, _ -> },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = {},
                    onOpenForecast = {},
                    onSaveCameraPosition = { _, _, _ -> },
                )
            }
        }

        composeRule.onNodeWithText("47.6598, 11.5761").assertIsDisplayed()
        composeRule.onAllNodesWithText("Lat", substring = true).assertCountEquals(0)
    }

    @Test
    fun mapContent_clickOnLaunchSiteMarkerShowsLaunchSiteCard() {
        val mapLoaded = AtomicBoolean(false)
        val selectedLaunchSite = AtomicReference<ParaglidingLaunchSite?>()
        val mapTapped = AtomicBoolean(false)
        val launchSites = mutableStateOf(emptyList<ParaglidingLaunchSite>())

        composeRule.setContent {
            LaunchSiteMapInteractionTestContent(
                launchSites = launchSites.value,
                mapLoaded = mapLoaded,
                selectedLaunchSite = selectedLaunchSite,
                mapTapped = mapTapped,
            )
        }

        composeRule.waitForInteractiveMap(mapLoaded)
        composeRule.runOnIdle {
            launchSites.value = listOf(launchSite)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(MapTestTags.MAP_CONTENT)
            .performTouchInput {
                click(center)
            }

        composeRule.waitUntil(timeoutMillis = MAP_INTERACTION_TIMEOUT_MILLIS) {
            selectedLaunchSite.get()?.id == launchSite.id
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithText(launchSite.name).assertIsDisplayed()
        composeRule.runOnIdle {
            assertFalse("Launch-site clicks must not select a coordinate marker", mapTapped.get())
        }
    }

    @Test
    fun mapContent_dragStartingOnLaunchSiteMarkerPansMap() {
        val mapLoaded = AtomicBoolean(false)
        val selectedLaunchSite = AtomicReference<ParaglidingLaunchSite?>()
        val mapTapped = AtomicBoolean(false)
        val cameraPosition = AtomicReference<CameraPosition>()
        val launchSites = mutableStateOf(emptyList<ParaglidingLaunchSite>())

        composeRule.setContent {
            LaunchSiteMapInteractionTestContent(
                launchSites = launchSites.value,
                mapLoaded = mapLoaded,
                selectedLaunchSite = selectedLaunchSite,
                mapTapped = mapTapped,
                cameraPosition = cameraPosition,
            )
        }

        composeRule.waitForInteractiveMap(mapLoaded, cameraPosition)
        composeRule.runOnIdle {
            launchSites.value = listOf(launchSite)
        }
        composeRule.waitForIdle()
        val beforeDrag = requireNotNull(cameraPosition.get())

        performShellSwipe(mapSwipeRightFromLaunchSiteIconCoordinates())

        waitForCameraMove(beforeDrag, cameraPosition)

        composeRule.runOnIdle {
            val afterDrag = requireNotNull(cameraPosition.get())
            assertTrue(
                "Dragging from a launch-site icon should pan the map",
                cameraTargetChanged(beforeDrag, afterDrag),
            )
            assertNull(
                "Dragging from a launch-site icon should not open the launch-site card",
                selectedLaunchSite.get(),
            )
            assertFalse(
                "Dragging from a launch-site icon should not select a coordinate marker",
                mapTapped.get(),
            )
        }
    }

    @Test
    fun mapContent_clickOnFavoriteMarkerSelectsFavorite() {
        val favorite = favoritePlaces.first()
        val mapLoaded = AtomicBoolean(false)
        val selectedFavorite = AtomicReference<SavedPlace?>()
        val mapTapped = AtomicBoolean(false)

        composeRule.setContent {
            FavoriteMapInteractionTestContent(
                favorite = favorite,
                mapLoaded = mapLoaded,
                selectedFavorite = selectedFavorite,
                mapTapped = mapTapped,
            )
        }

        composeRule.waitForInteractiveMap(mapLoaded)

        composeRule.onNodeWithTag(MapTestTags.MAP_CONTENT)
            .performTouchInput {
                click(center)
            }

        composeRule.waitUntil(timeoutMillis = MAP_INTERACTION_TIMEOUT_MILLIS) {
            selectedFavorite.get()?.id == favorite.id
        }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertFalse(
                "Favorite marker clicks must not select a coordinate marker",
                mapTapped.get(),
            )
        }
    }

    @Test
    fun mapContent_dragStartingOnFavoriteMarkerPansMap() {
        val favorite = favoritePlaces.first()
        val mapLoaded = AtomicBoolean(false)
        val selectedFavorite = AtomicReference<SavedPlace?>()
        val mapTapped = AtomicBoolean(false)
        val cameraPosition = AtomicReference<CameraPosition>()

        composeRule.setContent {
            FavoriteMapInteractionTestContent(
                favorite = favorite,
                mapLoaded = mapLoaded,
                selectedFavorite = selectedFavorite,
                mapTapped = mapTapped,
                cameraPosition = cameraPosition,
            )
        }

        composeRule.waitForInteractiveMap(mapLoaded, cameraPosition)
        val beforeDrag = requireNotNull(cameraPosition.get())

        performShellSwipe(mapSwipeRightFromCenterCoordinates())

        waitForCameraMove(beforeDrag, cameraPosition)

        composeRule.runOnIdle {
            val afterDrag = requireNotNull(cameraPosition.get())
            assertTrue(
                "Dragging from a favorite marker should pan the map",
                cameraTargetChanged(beforeDrag, afterDrag),
            )
            assertNull(
                "Dragging from a favorite marker should not select the favorite",
                selectedFavorite.get(),
            )
            assertFalse(
                "Dragging from a favorite marker should not select a coordinate marker",
                mapTapped.get(),
            )
        }
    }

    @Composable
    private fun LaunchSiteMapInteractionTestContent(
        launchSites: List<ParaglidingLaunchSite>,
        mapLoaded: AtomicBoolean,
        selectedLaunchSite: AtomicReference<ParaglidingLaunchSite?>,
        mapTapped: AtomicBoolean,
        cameraPosition: AtomicReference<CameraPosition> = AtomicReference(),
    ) {
        CloudbasePredictorTheme {
            val cameraState = rememberCameraState(firstPosition = launchSiteCameraPosition())
            val selectedLaunchSiteState = remember { mutableStateOf<ParaglidingLaunchSite?>(null) }

            LaunchedEffect(cameraState) {
                snapshotFlow { cameraState.position }.collect { position ->
                    cameraPosition.set(position)
                }
            }

            Box(
                modifier = Modifier.size(width = 320.dp, height = 420.dp),
            ) {
                MapContent(
                    mapLayer = MapLayerPreference.OPENTOPOMAP,
                    showLaunchSites = true,
                    cameraState = cameraState,
                    markerLayerData = buildMapMarkerLayerData(
                        MapUiState(launchSites = launchSites),
                    ),
                    onMapLoadFailed = {},
                    onMapLoadFinished = { mapLoaded.set(true) },
                    onMapTapped = { _, _ -> mapTapped.set(true) },
                    onFavoriteTapped = {},
                    onLaunchSiteTapped = { site ->
                        selectedLaunchSite.set(site)
                        selectedLaunchSiteState.value = site
                    },
                )

                MapSelectionCards(
                    selectedPlace = null,
                    selectedLaunchSite = selectedLaunchSiteState.value,
                    selectedFavoriteLaunchSite = null,
                    onOpenForecast = {},
                    onDismissSelection = {
                        selectedLaunchSite.set(null)
                        selectedLaunchSiteState.value = null
                    },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }

    @Composable
    private fun FavoriteMapInteractionTestContent(
        favorite: SavedPlace,
        mapLoaded: AtomicBoolean,
        selectedFavorite: AtomicReference<SavedPlace?>,
        mapTapped: AtomicBoolean,
        cameraPosition: AtomicReference<CameraPosition> = AtomicReference(),
    ) {
        CloudbasePredictorTheme {
            val cameraState = rememberCameraState(firstPosition = favoriteCameraPosition(favorite))

            LaunchedEffect(cameraState) {
                snapshotFlow { cameraState.position }.collect { position ->
                    cameraPosition.set(position)
                }
            }

            Box(
                modifier = Modifier.size(width = 320.dp, height = 420.dp),
            ) {
                MapContent(
                    mapLayer = MapLayerPreference.OPENTOPOMAP,
                    showLaunchSites = true,
                    cameraState = cameraState,
                    markerLayerData = buildMapMarkerLayerData(
                        MapUiState(favoritePlaces = listOf(favorite)),
                    ),
                    onMapLoadFailed = {},
                    onMapLoadFinished = { mapLoaded.set(true) },
                    onMapTapped = { _, _ -> mapTapped.set(true) },
                    onFavoriteTapped = { selectedFavorite.set(it) },
                    onLaunchSiteTapped = {},
                )
            }
        }
    }

    private fun mapSwipeRightFromLaunchSiteIconCoordinates(): ShellSwipeCoordinates {
        return mapSwipeRightCoordinates { mapView ->
            val launchSiteIconCenterYOffsetPx =
                (LAUNCH_SITE_ICON_SIZE.value * mapView.resources.displayMetrics.density / 2f).toInt()
            mapView.height / 2 - launchSiteIconCenterYOffsetPx
        }
    }

    private fun mapSwipeRightFromCenterCoordinates(): ShellSwipeCoordinates {
        return mapSwipeRightCoordinates { mapView ->
            mapView.height / 2
        }
    }

    private fun mapSwipeRightCoordinates(
        startYInMapView: (MapView) -> Int,
    ): ShellSwipeCoordinates {
        val coordinates = AtomicReference<ShellSwipeCoordinates>()

        composeRule.runOnIdle {
            val contentView = composeRule.activity.findViewById<View>(android.R.id.content)
            val mapView = requireNotNull(contentView.findMapView()) {
                "MapView should be present before swiping"
            }
            val location = IntArray(2)
            mapView.getLocationOnScreen(location)
            val startY = location[1] + startYInMapView(mapView)
            coordinates.set(
                ShellSwipeCoordinates(
                    startX = location[0] + mapView.width / 2,
                    startY = startY,
                    endX = location[0] + mapView.width - 8,
                    endY = startY,
                ),
            )
        }

        return requireNotNull(coordinates.get())
    }

    private fun performShellSwipe(coordinates: ShellSwipeCoordinates) {
        ShellInput.swipe(
            activity = composeRule.activity,
            startX = coordinates.startX,
            startY = coordinates.startY,
            endX = coordinates.endX,
            endY = coordinates.endY,
        )
    }

    private fun waitForCameraMove(
        beforeDrag: CameraPosition,
        cameraPosition: AtomicReference<CameraPosition>,
    ) {
        try {
            composeRule.waitUntil(timeoutMillis = MAP_INTERACTION_TIMEOUT_MILLIS) {
                val afterDrag = cameraPosition.get() ?: return@waitUntil false
                cameraTargetChanged(beforeDrag, afterDrag)
            }
        } catch (timeout: ComposeTimeoutException) {
            val windows = ShellInput.logWindows("camera did not move after the shell swipe")
            throw AssertionError("Camera did not move after the shell swipe; $windows", timeout)
        }
    }

    private data class ShellSwipeCoordinates(
        val startX: Int,
        val startY: Int,
        val endX: Int,
        val endY: Int,
    )

    private companion object {
        private const val MAP_INTERACTION_TIMEOUT_MILLIS = 15_000L
        private const val CAMERA_MOVE_EPSILON_DEGREES = 0.00001
        private const val ZOOM_EPSILON = 0.01

        // From zoom 3 to the least zoom of any phone or tablet, below 2.
        private const val MAX_ZOOM_OUT_STEPS = 8
        private const val MAP_SETTLE_MILLIS = 1_000L
        private const val PINCH_IN_RATIO = 2.5f
        private const val PINCH_OUT_RATIO = 0.3f
        private const val PINCH_START_SPAN_DIVISOR = 6f
        private const val PINCH_MILLIS = 400L

        // The middle of the visible bounds, which the projection rounds a little.
        private const val CENTER_EPSILON_DEGREES = 0.0005

        val favoritePlaces = listOf(
            SavedPlace(
                id = "favorite-interlaken",
                name = "Interlaken",
                latitude = 46.5582,
                longitude = 7.8354,
                isFavorite = true,
            ),
            SavedPlace(
                id = "favorite-zurich",
                name = "Zurich",
                latitude = 47.3769,
                longitude = 8.5417,
                isFavorite = true,
            ),
        )

        val launchSite = ParaglidingLaunchSite(
            id = "launch-saint-hilaire",
            name = "Saint Hilaire du Touvet",
            latitude = 45.3069,
            longitude = 5.88806,
        )

        fun launchSiteCameraPosition(): CameraPosition {
            return CameraPosition(
                target = Position(
                    longitude = launchSite.longitude,
                    latitude = launchSite.latitude,
                ),
                zoom = 13.0,
            )
        }

        fun favoriteCameraPosition(favorite: SavedPlace): CameraPosition {
            return CameraPosition(
                target = Position(
                    longitude = favorite.longitude,
                    latitude = favorite.latitude,
                ),
                zoom = 13.0,
            )
        }

        fun ComposeContentTestRule.waitForInteractiveMap(
            mapLoaded: AtomicBoolean,
            cameraPosition: AtomicReference<CameraPosition>? = null,
        ) {
            waitUntil(timeoutMillis = MAP_INTERACTION_TIMEOUT_MILLIS) {
                mapLoaded.get() && (cameraPosition == null || cameraPosition.get() != null)
            }
            waitForIdle()
            assertTrue("Map should load before interaction", mapLoaded.get())
            if (cameraPosition != null) {
                assertNotNull(
                    "Camera position should be observed before interaction",
                    cameraPosition.get(),
                )
            }
        }

        fun cameraTargetChanged(
            before: CameraPosition,
            after: CameraPosition,
        ): Boolean {
            return abs(before.target.latitude - after.target.latitude) > CAMERA_MOVE_EPSILON_DEGREES ||
                abs(before.target.longitude - after.target.longitude) > CAMERA_MOVE_EPSILON_DEGREES
        }
    }
}

private fun View.findMapView(): MapView? {
    if (this is MapView) return this
    if (this !is ViewGroup) return null

    for (index in 0 until childCount) {
        val childMapView = getChildAt(index).findMapView()
        if (childMapView != null) return childMapView
    }

    return null
}

@Preview(showBackground = true)
@Composable
private fun MapScreenTestPreview() {
    CloudbasePredictorTheme {
        MapScreen(
            uiState = PreviewData.mapUiState,
            onMapTapped = { _, _ -> },
            onFavoriteTapped = {},
            onLaunchSiteTapped = {},
            onOpenForecast = {},
            onSaveCameraPosition = { _, _, _ -> },
        )
    }
}
