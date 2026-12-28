package com.cloudbasepredictor.ui.screens.forecast

import android.content.res.Configuration
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.altitudeAxisUnitLabel
import com.cloudbasepredictor.data.units.formatAltitudeMeters
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.ui.places.PlacesOverviewList
import com.cloudbasepredictor.ui.places.buildPlacesOverviewRows
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.cloudbasepredictor.data.places.DaySummary
import com.cloudbasepredictor.data.places.ForecastSummary
import com.cloudbasepredictor.data.places.GoodHour
import com.cloudbasepredictor.data.places.PLACES_SUMMARY_VERSION
import com.cloudbasepredictor.data.places.PlaceForecastSummary
import com.cloudbasepredictor.data.places.PlaceOverviewEntry
import com.cloudbasepredictor.data.places.PlacesOverviewState
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testutil.SimulatedTestData
import com.cloudbasepredictor.ui.places.ForecastPlacesOverview
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The list of places of the forecast screen: what its rows offer and where a tap leads. */
@RunWith(AndroidJUnit4::class)
class PlacesListScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun forecastScreen_placeNameOpensTheListOfPlaces() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val zurichPlace = SavedPlace(
            id = "favorite-zurich",
            name = "Zurich",
            latitude = 47.3769,
            longitude = 8.5417,
            isFavorite = true,
        )
        val favoritePlaces = listOf(SimulatedTestData.brauneckPlace, zurichPlace)
        var selectedPlace: SavedPlace? = null
        var loadedPlace: SavedPlace? = null
        var isListShown = false

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context).copy(
                        favoritePlaces = favoritePlaces,
                    ),
                    onDateSelected = {},
                    onFavoriteSelected = { selectedPlace = it },
                    onOpenMap = {},
                    placesOverview = ForecastPlacesOverview(PlacesOverviewState.EMPTY, nowMillis = 0L),
                    onPlacesShown = { isListShown = it },
                    onLoadPlaceForecast = { loadedPlace = it },
                )
            }
        }

        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(true, isListShown) }
        // Zurich has no forecast yet: the list offers to load it.
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LOAD_PREFIX + zurichPlace.id).performClick()
        composeRule.runOnIdle { assertEquals(zurichPlace, loadedPlace) }

        composeRule.onNodeWithText(zurichPlace.name).assertIsDisplayed().performClick()

        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(zurichPlace, selectedPlace)
            assertEquals(false, isListShown)
        }
    }

    @Test
    fun forecastScreen_theListOffersToSortByTheDistanceFromTheDevice_onceItIsKnown() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val brauneck = SimulatedTestData.brauneckPlace
        // From Brauneck, Kössen is the nearer; from a device in Zurich, Zurich is.
        val koessen = SavedPlace("favorite-koessen", "Koessen", 47.6700, 12.4000, isFavorite = true)
        val zurich = SavedPlace("favorite-zurich", "Zurich", 47.3769, 8.5417, isFavorite = true)
        var device by mutableStateOf<PlaceLocation?>(null)
        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = SimulatedTestData.forecastUiState(context).copy(
                        favoritePlaces = listOf(brauneck, koessen, zurich),
                    ),
                    onDateSelected = {},
                    onFavoriteSelected = {},
                    onOpenMap = {},
                    placesOverview = ForecastPlacesOverview(PlacesOverviewState.EMPTY, 0L, device),
                    onPlacesShown = {},
                    onLoadPlaceForecast = {},
                )
            }
        }
        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertIsDisplayed()
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_SORT_BY_DISTANCE).assertDoesNotExist()
        assertTrue(top(koessen.name) < top(zurich.name))

        device = PlaceLocation(latitude = 47.37, longitude = 8.54)
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_SORT_BY_DISTANCE).performClick()

        val sectionTitle = context.getString(R.string.places_by_distance_from_you_section)
        composeRule.waitUntil(5_000L) {
            composeRule.onAllNodesWithText(sectionTitle, ignoreCase = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitUntil(5_000L) { top(zurich.name) < top(koessen.name) }
    }

    private fun top(text: String): Float =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().first().boundsInRoot.top

    @Test
    fun forecastScreen_aDayOfAPlaceInTheListOpensThatPlaceOnThatDay() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val brauneck = SimulatedTestData.brauneckPlace
        val zurichPlace = SavedPlace("favorite-zurich", "Zurich", 47.3769, 8.5417, isFavorite = true)
        val uiState = SimulatedTestData.forecastUiState(context).copy(favoritePlaces = listOf(brauneck, zurichPlace))
        val date = uiState.dayChips.first().date
        val forecast = PlaceForecastSummary(
            fetchedAtMillis = 0L,
            resolvedModel = ForecastModel.ICON_SEAMLESS,
            expiresAtMillis = Long.MAX_VALUE,
            modelRun = null,
            summary = ForecastSummary(
                version = PLACES_SUMMARY_VERSION,
                terrainKnown = true,
                days = listOf(DaySummary(date, listOf(GoodHour(13, 2.1f)), bestHeightM = 900, reason = null)),
            ),
        )
        val overview = ForecastPlacesOverview(
            PlacesOverviewState(
                entries = mapOf(
                    brauneck.id to PlaceOverviewEntry(forecast = forecast),
                    zurichPlace.id to PlaceOverviewEntry(forecast = forecast),
                ),
                model = ForecastModel.ICON_SEAMLESS,
            ),
            nowMillis = 0L,
        )
        var openedDay: Pair<SavedPlace, String>? = null
        var shownDate: String? = null

        composeRule.setContent {
            CloudbasePredictorTheme {
                ForecastScreen(
                    uiState = uiState,
                    onDateSelected = { shownDate = it },
                    onOpenMap = {},
                    placesOverview = overview,
                    onPlaceDaySelected = { place, day -> openedDay = place to day },
                )
            }
        }

        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        composeRule.onNodeWithTag("${ForecastTestTags.PLACES_CELL_PREFIX}${zurichPlace.id}:$date")
            .assertIsDisplayed()
            .performClick()
        composeRule.onNodeWithTag(ForecastTestTags.PLACES_LIST).assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(zurichPlace to date, openedDay) }

        // A day of the place on screen only changes the day.
        composeRule.onNodeWithTag(ForecastTestTags.PLACE_NAME_BUTTON).performClick()
        composeRule.onNodeWithTag("${ForecastTestTags.PLACES_CELL_PREFIX}${brauneck.id}:$date").performClick()
        composeRule.runOnIdle {
            assertEquals(date, shownDate)
            assertEquals(zurichPlace to date, openedDay)
        }
    }

    /**
     * Each of the nine languages on the narrowest phone: no day title is cut, the longest being
     * "Aujourd'hui", and the heights in the cells are written as the charts write them.
     */
    @Test
    fun placesList_dayTitlesFitAndHeightsMatchTheChartsInEveryLanguage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val data = PlacesOverviewPreviewData
        val units = UnitPreset.METRIC_KMH.resolveDisplayUnits()
        val height = formatAltitudeMeters(BRAUNECK_TODAY_HEIGHT_M, units)
        var language by mutableStateOf(LANGUAGES.first())
        composeRule.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.Locales(LocaleList(language))) {
                CloudbasePredictorTheme {
                    Surface(Modifier.width(NARROW_PHONE_WIDTH)) {
                        val strings = forecastScreenStrings()
                        PlacesOverviewList(
                            strings = strings.places,
                            formatAge = PlacesOverviewPreviewData::age,
                            errorText = strings::loadError,
                            rows = buildPlacesOverviewRows(data.brauneck, data.favoritePlaces, data.state),
                            days = dayChips(context, language),
                            selectedDate = data.dayChips.first().date,
                            modelName = ForecastModel.ICON_SEAMLESS.displayName,
                            units = units,
                            nowMillis = data.nowMillis,
                            onDaySelected = { _, _ -> },
                            onPlaceSelected = {},
                            onLoad = {},
                        )
                    }
                }
            }
        }

        // The charts keep "km" and "m" in every language, so the cells do too.
        assertTrue(height.endsWith(altitudeAxisUnitLabel(units)))
        LANGUAGES.forEach { tag ->
            composeRule.runOnIdle { language = tag }
            composeRule.waitForIdle()
            val titles = dayChips(context, tag).map { it.title }
            titles.distinct().forEach { title ->
                composeRule.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().forEach { node ->
                    val layouts = mutableListOf<TextLayoutResult>()
                    node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
                    assertTrue("$tag: no layout of $title", layouts.isNotEmpty())
                    // A title too wide ends in an ellipsis; the layout's own width overflow is off by rounding.
                    val layout = layouts.single()
                    assertFalse("$tag: $title is cut", layout.isLineEllipsized(0) || layout.didOverflowHeight)
                }
            }
            assertTrue(
                "$tag: no cell says $height",
                composeRule.onAllNodes(hasContentDescription(height, substring = true))
                    .fetchSemanticsNodes().isNotEmpty(),
            )
        }
    }

    private fun localizedToday(context: android.content.Context, tag: String): String {
        val configuration = Configuration(context.resources.configuration)
        configuration.setLocale(Locale.forLanguageTag(tag))
        return context.createConfigurationContext(configuration).getString(R.string.forecast_summary_today)
    }

    /** The days of the preview week as the app titles them in [tag]: today, then short weekdays. */
    private fun dayChips(context: android.content.Context, tag: String): List<ForecastDayChipUiModel> {
        val parse = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val weekday = SimpleDateFormat("EEE", Locale.forLanguageTag(tag)).apply { timeZone = parse.timeZone }
        return PlacesOverviewPreviewData.dayChips.mapIndexed { index, day ->
            val title = if (index == 0) localizedToday(context, tag) else weekday.format(parse.parse(day.date)!!)
            day.copy(title = title)
        }
    }

    private companion object {
        val LANGUAGES = listOf("en", "de", "es", "fr", "pt", "ru", "th", "ka", "zh-CN")
        val NARROW_PHONE_WIDTH = 320.dp
        const val BRAUNECK_TODAY_HEIGHT_M = 1300f
    }
}
