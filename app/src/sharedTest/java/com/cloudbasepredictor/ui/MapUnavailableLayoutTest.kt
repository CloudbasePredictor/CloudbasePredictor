package com.cloudbasepredictor.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.search.PlaceSearch
import com.cloudbasepredictor.data.search.PlaceSearchState
import com.cloudbasepredictor.data.search.SearchOrigin
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.testutil.LayoutCase
import com.cloudbasepredictor.testutil.LayoutCheck
import com.cloudbasepredictor.testutil.SystemBars
import com.cloudbasepredictor.testutil.checkLayouts
import com.cloudbasepredictor.testutil.layoutCases
import com.cloudbasepredictor.testutil.layoutCasesWithRail
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.components.rememberRestingMapLoader
import com.cloudbasepredictor.ui.places.NearMeState
import com.cloudbasepredictor.ui.places.NearMeStatus
import com.cloudbasepredictor.ui.places.rememberNearMeState
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.map.MapPane
import com.cloudbasepredictor.ui.screens.map.MapPlacesState
import com.cloudbasepredictor.ui.screens.map.MapScreen
import com.cloudbasepredictor.ui.places.MapSearchTestTags
import com.cloudbasepredictor.ui.screens.map.MapUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The message of a map that cannot be loaded keeps clear of the other controls over the map. */
@RunWith(AndroidJUnit4::class)
class MapUnavailableLayoutTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var error: MutableState<String?>
    private lateinit var texts: Context

    @Test
    fun message_keepsClearOfTheControls() {
        composeRule.checkLayouts(
            cases = layoutCasesWithRail(*LANGUAGES) + LANGUAGES.flatMap { language ->
                // The page beside the rail of phones on their side, 640, 732 and 780 dp wide.
                listOf(560.dp, 652.dp, 700.dp).map { LayoutCase(DpSize(it, 360.dp), 1f, language, SystemBars.GESTURE) }
            },
            variants = listOf(MapUiState()),
            content = { uiState -> UnavailableMap(uiState) },
        ) {
            checkMessage(isWhole = case.fontScale == 1f || case.fontScale <= LARGER_FONT && !isPhoneOnItsSide())
            // The layers lead to another map provider; the shortest phone on its side has no room for them.
            if (case.fontScale == 1f && case.size.width != 560.dp) {
                checkControls(listOf(node(hasTestTag(MapTestTags.LAYER_BUTTON))))
            }
            checkRetry()
        }
    }

    @Test
    fun message_keepsClearOfTheCardOfASelectedPlace() {
        composeRule.checkLayouts(
            cases = layoutCases(*LANGUAGES),
            variants = listOf(
                MapUiState(selectedPlace = PreviewData.savedPlace),
                MapUiState(selectedLaunchSite = PreviewData.paraglidingLaunchSite),
            ),
            content = { uiState -> UnavailableMap(uiState) },
        ) {
            checkMessage(isWhole = case.fontScale == 1f)
            if (case.fontScale <= LARGER_FONT) {
                checkControls(
                    listOf(MapTestTags.SELECTION_CARD_CLOSE_BUTTON, MapTestTags.SELECTION_CARD_OPEN_BUTTON)
                        .map { node(hasTestTag(it)) },
                )
            }
            checkRetry()
        }
    }

    @Test
    fun message_keepsClearOfTheControlsInAPane() {
        composeRule.checkLayouts(
            cases = LANGUAGES.flatMap { language ->
                listOf(1f, LARGER_FONT, 2f).flatMap { font ->
                    PANES_BESIDE_FORECAST.map { LayoutCase(it, font, language, SystemBars.GESTURE) } +
                        PANES_BELOW_FORECAST.map {
                            LayoutCase(it, font, language, SystemBars.THREE_BUTTON.belowOtherPane())
                        }
                }
            },
            variants = listOf(MapUiState(), MapUiState(selectedLaunchSite = PreviewData.paraglidingLaunchSite)),
            content = { uiState -> UnavailableMap(uiState, isPane = true) },
        ) {
            // The panes beside the forecast of a phone on its side and the lowest one under that of a small
            // foldable are too small for the text, which scrolls; in Georgian also the next wider one.
            val scrolls = case.size in SMALL_PANES + PANES_BELOW_FORECAST.first() ||
                case.size.height == LOWEST_PANE && case.language == "ka"
            checkMessage(isWhole = case.fontScale == 1f && !scrolls)
            checkRetry()
        }
    }

    /** In a pane too low for two cards, the answer to a tap on Near me takes the place of the message. */
    @Test
    fun nearMe_showsItsCardInALowPane() {
        composeRule.checkLayouts(
            cases = (PANES_BELOW_FORECAST + SMALL_PANES).map { LayoutCase(it, 1f, "en", SystemBars.GESTURE) },
            variants = listOf(MapUiState()),
            content = { uiState ->
                UnavailableMap(uiState, isPane = true, nearMe = remember { NearMeState(NearMeStatus.Denied) })
            },
        ) {
            checkControls(listOf(node(hasTestTag(MapTestTags.NEAR_ME_ACTION_BUTTON))))
        }
    }

    @Composable
    private fun UnavailableMap(
        uiState: MapUiState,
        isPane: Boolean = false,
        nearMe: NearMeState = rememberNearMeState(),
    ) {
        texts = LocalContext.current
        val loadError = remember { mutableStateOf<String?>(null) }
        error = loadError
        val site = PreviewData.paraglidingLaunchSite
        CompositionLocalProvider(LocalInspectionMode provides true) {
            MapScreen(
                uiState = uiState,
                onMapTapped = { _, _ -> },
                onFavoriteTapped = {},
                onLaunchSiteTapped = {},
                onOpenForecast = {},
                onSaveCameraPosition = { _, _, _ -> },
                places = MAP_WITH_SEARCH,
                hasNavigationRail = isPane,
                pane = if (isPane) {
                    MapPane(
                        place = PlaceLocation(site.latitude, site.longitude, site.name),
                        isForecastOpen = true,
                        isBelowForecast = false,
                        onClose = {},
                        loader = rememberRestingMapLoader(),
                    )
                } else {
                    null
                },
                nearMe = nearMe,
                mapLoadErrorState = loadError,
            )
        }
        // The map fails once the screen has started to load it.
        LaunchedEffect(Unit) { loadError.value = "no network" }
    }

    /** The texts and Retry stand clear of every control; [isWhole] texts show without scrolling. */
    private fun LayoutCheck.checkMessage(isWhole: Boolean) {
        val title = node(hasText(texts.getString(R.string.map_unavailable_title)))
        val message = node(hasText(texts.getString(R.string.map_unavailable_message)))
        val retry = node(hasText(texts.getString(R.string.action_retry)))
        val shown = listOf(title, message, retry).map { it to visibleOf(it) }
        shown.forEach { (node, visible) ->
            val height = node.boundsDp().height
            require(!isWhole && node != retry || visible.height >= height - PIXEL_SLACK_DP) {
                "only ${visible.height} of $height dp of ${node.label()} show"
            }
        }
        val titleHeight = shown.first().second.height
        require(case.fontScale > LARGER_FONT || titleHeight >= MIN_TITLE_DP) {
            "only $titleHeight dp of the title show"
        }
        // In the lowest panes the card stands on the search and the chips, as other cards do.
        val isLowest = case.size.height == LOWEST_PANE || case.size in SMALL_PANES && case.fontScale > LARGER_FONT
        val controls = if (isLowest) CONTROLS - CONTROLS_AT_THE_TOP else CONTROLS
        controls.flatMap { tag -> nodes(hasTestTag(tag)) }.filter { it.layoutInfo.isPlaced }.forEach { control ->
            shown.forEach { (node, visible) ->
                val shared = control.boundsDp().intersect(visible)
                require(shared.width <= PIXEL_SLACK_DP || shared.height <= PIXEL_SLACK_DP) {
                    "${control.label()} covers $shared of ${node.label()}"
                }
            }
        }
        checkControls(listOf(retry))
    }

    private fun LayoutCheck.isPhoneOnItsSide() = case.size.height == 360.dp

    private fun LayoutCheck.checkRetry() {
        composeRule.onNodeWithText(texts.getString(R.string.action_retry)).performClick()
        composeRule.waitForIdle()
        require(error.value == null) { "a tap on Retry does not reach it" }
    }

    /** What the scrolling parents leave of the node. */
    private fun LayoutCheck.visibleOf(node: SemanticsNode): Rect {
        val whole = node.boundsDp()
        val density = node.layoutInfo.density.density
        val clipped = node.boundsInRoot
        val top = whole.top + (clipped.top - node.positionInRoot.y) / density
        return Rect(whole.left, top, whole.right, top + clipped.height / density)
    }

    private companion object {
        val LANGUAGES = arrayOf("en", "de", "ru", "fr", "es", "pt", "ka", "th", "zh-CN")
        const val LARGER_FONT = 1.3f
        const val MIN_TITLE_DP = 15f

        val LOWEST_PANE = 200.dp

        /** Beside the forecast of a phone on its side. */
        val SMALL_PANES = listOf(DpSize(214.dp, 360.dp), DpSize(264.dp, 320.dp))
        val PANES_BESIDE_FORECAST = SMALL_PANES + DpSize(380.dp, 800.dp)
        val PANES_BELOW_FORECAST =
            listOf(DpSize(520.dp, LOWEST_PANE), DpSize(600.dp, LOWEST_PANE), DpSize(800.dp, 480.dp))

        val CONTROLS_AT_THE_TOP =
            MapTestTags.run { listOf(MapSearchTestTags.BAR, FAVORITES_CHIP, RECENT_CHIP, LAUNCH_SITES_CHIP) }
        val CONTROLS = CONTROLS_AT_THE_TOP + MapTestTags.run {
            listOf(
                SETTINGS_BUTTON, CLOSE_BUTTON, NORTH_BUTTON, LAYER_BUTTON, ZOOM_IN_BUTTON, ZOOM_OUT_BUTTON,
                NEAR_ME_BUTTON, SELECTION_CARD, ATTRIBUTION_OVERLAY,
            )
        }

        val MAP_WITH_SEARCH = MapPlacesState(
            placeSearch = object : PlaceSearch {
                override fun results(queries: Flow<String>, origin: () -> SearchOrigin?) = emptyFlow<PlaceSearchState>()
            },
        )
    }
}
