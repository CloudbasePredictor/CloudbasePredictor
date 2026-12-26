@file:Suppress("FunctionNaming", "MagicNumber", "TooManyFunctions")

package com.cloudbasepredictor.ui.preview

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.ForecastAgeUnit
import com.cloudbasepredictor.data.places.DaySummary
import com.cloudbasepredictor.data.places.ForecastSummary
import com.cloudbasepredictor.data.places.GoodHour
import com.cloudbasepredictor.data.places.NoFlyingReason
import com.cloudbasepredictor.data.places.PLACES_SUMMARY_VERSION
import com.cloudbasepredictor.data.places.PlaceForecastSummary
import com.cloudbasepredictor.data.places.PlaceOverviewEntry
import com.cloudbasepredictor.data.places.PlacesOverviewState
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.places.PlacesOverviewStrings
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The list of places around Brauneck in a varied week: full and short days, rain, wind, low and weak ones, near
 * places loaded a few minutes ago, older ones drawn in outlines and a place without a forecast. It is the
 * showcase picture of the list, also for the store images.
 */
object PlacesOverviewPreviewData {
    /** Saturday, 11 July 2026, 10:30 in Bavaria. */
    const val nowMillis = 1_783_758_600_000L

    /** The button below the favorites of the map. */
    const val addManually = "Add manually"

    val strings = PlacesOverviewStrings(
        title = "Places",
        openList = "Open the list of places",
        nearSection = "Near %s",
        fartherSection = "Farther",
        shownNow = "shown now",
        distanceKm = "%s km",
        distanceMiles = "%s mi",
        loadForecast = "Load forecast",
        reasonRain = "rain",
        reasonWind = "wind %s",
        reasonLow = "low",
        reasonWeak = "weak",
        legendThermals = "usable thermals, 8–20 h",
        legendHeight = "%s above the place",
        legendSavedEarlier = "saved earlier",
        fullDay = "3 or more hours of usable thermals in a row",
        shortDay = "1 or 2 hours of usable thermals",
        noForecast = "no forecast",
        noFavorites = "Save places with the star to see them here side by side.",
        errorOffline = "no connection",
        errorRateLimited = "service busy, wait",
        errorFailed = "not loaded",
        rowActions = "Actions for %s",
        open = "Open",
        rename = "Rename",
        renameTitle = "Rename place",
        shareAll = "Share all",
        distanceFromYou = "%s from you",
        sortByDistanceFromYou = "Nearest to me",
        byDistanceFromYouSection = "By distance from you",
    )

    val dayChips = listOf(
        ForecastDayChipUiModel(title = "Today", subtitle = "11 Jul", date = "2026-07-11"),
        ForecastDayChipUiModel(title = "Sun", subtitle = "12 Jul", date = "2026-07-12"),
        ForecastDayChipUiModel(title = "Mon", subtitle = "13 Jul", date = "2026-07-13"),
        ForecastDayChipUiModel(title = "Tue", subtitle = "14 Jul", date = "2026-07-14"),
        ForecastDayChipUiModel(title = "Wed", subtitle = "15 Jul", date = "2026-07-15"),
        ForecastDayChipUiModel(title = "Thu", subtitle = "16 Jul", date = "2026-07-16"),
        ForecastDayChipUiModel(title = "Fri", subtitle = "17 Jul", date = "2026-07-17"),
    )

    private val dates = dayChips.map(ForecastDayChipUiModel::date)

    val brauneck = favorite("Brauneck", 47.6635, 11.5237)
    private val blomberg = favorite("Blomberg", 47.7400, 11.5050)
    private val herzogstand = favorite("Herzogstand", 47.6080, 11.3290)
    private val wallberg = favorite("Wallberg", 47.6650, 11.7920)
    private val hochries = favorite("Hochries", 47.7470, 12.2470)
    private val koessen = favorite("Kössen", 47.6520, 12.4070)
    private val nebelhorn = favorite("Nebelhorn", 47.4210, 10.3420)
    private val bischling = favorite("Bischling", 47.4570, 13.2620)
    private val greifenburg = favorite("Greifenburg", 46.7700, 13.1270)
    private val bassano = favorite("Bassano", 45.8040, 11.7660)
    private val annecy = favorite("Annecy", 45.8130, 6.2470)

    val favoritePlaces = listOf(
        brauneck, blomberg, herzogstand, wallberg, hochries, koessen, nebelhorn, bischling, greifenburg, bassano,
        annecy,
    )

    val state = PlacesOverviewState(
        model = ForecastModel.ICON_SEAMLESS,
        entries = mapOf(
            brauneck.id to fresh(
                full(9..16, 2.4f, 1300),
                full(10..17, 3.0f, 2100),
                short(13..14, 1.9f, 900),
                rain(),
                wind(38),
                short(12..13, 2.0f, 800),
                full(10..16, 2.7f, 1900),
            ),
            blomberg.id to fresh(
                full(10..15, 2.2f, 1400),
                full(9..16, 2.8f, 2000),
                short(13..13, 1.8f, 700),
                rain(),
                wind(36),
                short(12..14, 1.9f, 700),
                full(10..16, 2.5f, 1700),
            ),
            herzogstand.id to fresh(
                full(10..14, 2.1f, 1200),
                full(9..16, 3.2f, 2200),
                low(),
                rain(),
                wind(41),
                low(),
                full(10..15, 2.4f, 1600),
            ),
            wallberg.id to fresh(
                full(9..15, 2.6f, 1300),
                full(9..17, 2.9f, 2100),
                short(13..14, 1.9f, 800),
                rain(),
                wind(35),
                short(13..14, 2.0f, 900),
                full(10..16, 2.6f, 1800),
            ),
            hochries.id to fresh(
                short(13..14, 1.9f, 1000),
                full(10..16, 2.5f, 1900),
                full(11..14, 2.0f, 1200),
                rain(),
                weak(),
                weak(),
                full(11..15, 2.3f, 1500),
            ),
            koessen.id to fresh(
                short(14..15, 1.9f, 900),
                full(10..16, 2.4f, 1800),
                full(11..15, 2.2f, 1400),
                rain(),
                weak(),
                short(13..14, 1.9f, 800),
                full(11..16, 2.4f, 1500),
            ),
            nebelhorn.id to fresh(
                full(10..15, 2.4f, 1300),
                full(9..16, 3.4f, 1800),
                wind(33),
                rain(),
                wind(44),
                wind(29),
                full(10..15, 2.6f, 1700),
            ),
            // A tap on Load forecast while offline.
            bischling.id to PlaceOverviewEntry(error = ForecastLoadError.Offline),
            // Out of date, and the service asked to wait when it was to load again.
            greifenburg.id to old(
                full(10..16, 3.1f, 2000),
                full(10..16, 3.4f, 2200),
                full(11..15, 2.4f, 1600),
                short(11..12, 2.0f, 1000),
            ).copy(error = ForecastLoadError.RateLimited()),
            bassano.id to old(full(11..16, 2.8f, 1300), rain(), rain(), full(11..16, 2.4f, 1200)),
            annecy.id to old(full(10..17, 2.7f, 1700), full(11..16, 2.5f, 1500), weak(), short(14..15, 1.9f, 1100)),
        ),
    )

    fun age(age: ForecastAge): String = when (age.unit) {
        ForecastAgeUnit.MINUTES -> "${age.value} min old"
        ForecastAgeUnit.HOURS -> "${age.value} h old"
        ForecastAgeUnit.DAYS -> "${age.value} days old"
    }

    /** As the forecast screen names the errors. */
    fun errorText(error: ForecastLoadError): String = when (error) {
        ForecastLoadError.Offline -> "No connection to the forecast service."
        is ForecastLoadError.RateLimited -> "Too many forecast requests right now. Wait a few minutes."
        else -> "The forecast could not be loaded."
    }

    private fun favorite(name: String, latitude: Double, longitude: Double) =
        SavedPlace.fromCoordinates(latitude, longitude).copy(name = name, isFavorite = true)

    private fun fresh(vararg days: (String) -> DaySummary) =
        entry(fetchedAt = nowMillis - 12 * MINUTE, expiresAt = nowMillis + 2 * HOUR, days = days)

    private fun old(vararg days: (String) -> DaySummary) =
        entry(fetchedAt = nowMillis - 39 * HOUR, expiresAt = nowMillis - 36 * HOUR, days = days)

    private fun entry(fetchedAt: Long, expiresAt: Long, days: Array<out (String) -> DaySummary>) = PlaceOverviewEntry(
        forecast = PlaceForecastSummary(
            fetchedAtMillis = fetchedAt,
            resolvedModel = ForecastModel.ICON_SEAMLESS,
            expiresAtMillis = expiresAt,
            modelRun = null,
            summary = ForecastSummary(
                version = PLACES_SUMMARY_VERSION,
                terrainKnown = true,
                days = days.mapIndexed { index, day -> day(dates[index]) },
            ),
        ),
    )

    private fun full(hours: IntRange, peakMps: Float, heightM: Int) = good(hours, peakMps, heightM)
    private fun short(hours: IntRange, peakMps: Float, heightM: Int) = good(hours, peakMps, heightM)

    /** Good [hours], strongest in their middle. */
    private fun good(hours: IntRange, peakMps: Float, heightM: Int): (String) -> DaySummary = { date ->
        val middle = (hours.first + hours.last) / 2f
        DaySummary(
            date = date,
            goodHours = hours.map { hour ->
                GoodHour(hour, (peakMps - kotlin.math.abs(hour - middle) * 0.25f).coerceAtLeast(1.8f))
            },
            bestHeightM = heightM,
            reason = null,
        )
    }

    private fun rain(): (String) -> DaySummary = none(NoFlyingReason.RAIN)
    private fun low(): (String) -> DaySummary = none(NoFlyingReason.LOW)
    private fun weak(): (String) -> DaySummary = none(NoFlyingReason.WEAK)
    private fun wind(kmh: Int): (String) -> DaySummary = none(NoFlyingReason.WIND, kmh)

    private fun none(reason: NoFlyingReason, windKmh: Int? = null): (String) -> DaySummary = { date ->
        DaySummary(date = date, goodHours = emptyList(), bestHeightM = null, reason = reason, windKmh = windKmh)
    }

    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
}

@Preview
@Composable
private fun PlacesOverviewPreviewDataPreview() {
    CloudbasePredictorTheme {
        Text(PlacesOverviewPreviewData.favoritePlaces.joinToString { it.name })
    }
}
