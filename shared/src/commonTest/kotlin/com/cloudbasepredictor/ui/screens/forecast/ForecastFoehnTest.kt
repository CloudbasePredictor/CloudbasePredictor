package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.foehn.FoehnDay
import com.cloudbasepredictor.data.foehn.FoehnPlaceWeather
import com.cloudbasepredictor.data.foehn.FoehnPointHour
import com.cloudbasepredictor.data.foehn.FoehnRepository
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.foehn.simulatedFoehnPressureSeries
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.data.forecast.epochDayOfIsoDate
import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
import com.cloudbasepredictor.domain.foehn.FoehnPlaceHour
import com.cloudbasepredictor.domain.foehn.FoehnPointValues
import com.cloudbasepredictor.domain.foehn.FoehnRegion
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.domain.foehn.RidgeSide
import com.cloudbasepredictor.ui.screens.forecast.views.FoehnStripFill
import com.cloudbasepredictor.ui.screens.forecast.views.FoehnStripRun
import com.cloudbasepredictor.ui.screens.forecast.views.foehnRunsText
import com.cloudbasepredictor.ui.screens.forecast.views.foehnStripRuns
import com.cloudbasepredictor.ui.screens.forecast.views.foehnThermalHatchColumns
import com.cloudbasepredictor.ui.screens.forecast.views.hatchesThermals
import com.cloudbasepredictor.ui.screens.forecast.views.stripFill
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ForecastFoehnTest {
    private val today = "2026-07-11"
    private val nowMillis = requireNotNull(epochDayOfIsoDate(today)) * DAY_MILLIS + 10 * HOUR_MILLIS

    /** A valley place without its own hours: the rules south of the ridge need a height. */
    private val valley = FoehnPlaceWeather(300.0, emptyMap())

    /** A week of days from today; the foehn has levels for the first five. */
    private val week = (0 until 7).map { index ->
        val date = isoDateOfEpochDay(requireNotNull(epochDayOfIsoDate(today)) + index)
        ForecastDayChipUiModel(title = "Day $index", subtitle = date, date = date)
    }

    private suspend fun simulatedState(latitude: Double, longitude: Double): FoehnState = requireNotNull(
        FoehnRepository(
            store = InMemoryForecastCacheStore(),
            fetch = { sector -> simulatedFoehnPressureSeries(sector, nowMillis) },
            enabled = flowOf(true),
            nowMillis = { nowMillis },
        ).observe(latitude, longitude).first { it !is FoehnState.Loading },
    )

    @Test
    fun theStripStandsOnlyOnDaysWithALevelOrMissingData() = runTest {
        val state = simulatedState(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE)

        val shown = week.indices.map { day -> buildForecastFoehn(state, week, day)?.foehn?.selectedDayHours != null }

        // Strong today, likely tomorrow, none, none (north foehn is for the south side), missing values, no levels.
        assertEquals(listOf(true, true, false, false, true, false, false), shown)
    }

    @Test
    fun theDaysGetTheirStrongestLevelOrAQuestionMark() = runTest {
        val presentation = assertNotNull(
            buildForecastFoehn(simulatedState(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE), week, selectedDayIndex = 0),
        )

        assertEquals(
            listOf(FoehnSignal.STRONG, FoehnSignal.LIKELY, null, null, FoehnSignal.NO_DATA, null, null),
            presentation.dayChips.map { it.foehnMark },
        )
        assertEquals(week.map { it.date }, presentation.dayChips.map { it.date })
        assertEquals(listOf(3, 2, 0), presentation.dayChips.mapNotNull { it.foehnMark }.map(::foehnMarkBars))
    }

    @Test
    fun theHoursOfADayFollowTheLimitsOfThePlace() = runTest {
        val foehn = assertNotNull(
            buildForecastFoehn(simulatedState(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE), week, selectedDayIndex = 0),
        ).foehn
        val hours = assertNotNull(foehn.selectedDayHours)

        assertEquals(FOEHN_SHOWN_HOURS.toList(), hours.keys.sorted())
        assertEquals(FoehnSignal.NONE, hours[8])
        assertEquals(FoehnSignal.POSSIBLE, hours[9])
        assertEquals(FoehnSignal.LIKELY, hours[11])
        assertEquals(FoehnSignal.STRONG, hours[22])
        // Brauneck lies far north of the ridge, where the foehn often stays above the valley.
        assertEquals(RidgeSide.NORTH, foehn.side)
        assertTrue(foehn.oftenMissesValley)
        assertEquals(listOf(2.0, 4.0, 8.0), foehn.days.first().limits)
        assertEquals("Bolzano", foehn.southPointName)
        assertEquals(FOEHN_FORECAST_DAYS, foehn.days.size)
        assertEquals(week.take(FOEHN_FORECAST_DAYS).map { it.title }, foehn.days.map { it.label })
    }

    @Test
    fun daysAfterTheForecastAreNamedByTheirDayOfTheMonth() = runTest {
        val state = simulatedState(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE)

        val foehn = assertNotNull(buildForecastFoehn(state, week.take(2), selectedDayIndex = 0)).foehn

        assertEquals(listOf("Day 0", "Day 1", "13", "14", "15"), foehn.days.map { it.label })
    }

    @Test
    fun missingValuesAreNoDataInTheStrip() = runTest {
        val foehn = assertNotNull(
            buildForecastFoehn(simulatedState(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE), week, selectedDayIndex = 4),
        ).foehn
        val hours = assertNotNull(foehn.selectedDayHours)

        assertEquals(FoehnSignal.NO_DATA, foehn.selectedDayMark)
        assertEquals(FoehnSignal.NONE, hours[11])
        assertEquals(FoehnSignal.NO_DATA, hours[12])
        val columns = hours.keys.sorted().map(::listOf)
        assertEquals(
            listOf(FoehnStripRun(first = 6, count = 11, signal = FoehnSignal.NO_DATA)),
            foehnStripRuns(columns, hours),
        )
    }

    @Test
    fun aFailedDownloadMarksTheDaysWithLevelsAsNoData() {
        val place = requireNotNull(FoehnRegion.locate(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE))

        val presentation = assertNotNull(buildForecastFoehn(FoehnState.Unavailable(place), week, selectedDayIndex = 0))

        assertEquals(
            List(FOEHN_FORECAST_DAYS) { FoehnSignal.NO_DATA } + listOf(null, null),
            presentation.dayChips.map { it.foehnMark },
        )
        assertTrue(assertNotNull(presentation.foehn.selectedDayHours).values.all { it == FoehnSignal.NO_DATA })
        // The sheet shows the days of the levels, every hour missing, and says why.
        assertTrue(presentation.foehn.isUnavailable)
        assertEquals(week.take(FOEHN_FORECAST_DAYS).map { it.date }, presentation.foehn.days.map { it.date })
        assertTrue(presentation.foehn.days.all { day -> (0 until 24).all { day.differencesHpa[it] == null } })
        val strings = englishForecastFoehnStrings
        assertEquals(
            strings.noFoehnData,
            strings.sheetTitle(presentation.foehn.side, presentation.foehn.selectedDayMark),
        )
    }

    @Test
    fun theSheetTitleNamesTheStrongestLevelOfTheDay() {
        val strings = englishForecastFoehnStrings

        assertEquals("Strong south foehn", strings.sheetTitle(RidgeSide.NORTH, FoehnSignal.STRONG))
        assertEquals("Likely north foehn", strings.sheetTitle(RidgeSide.SOUTH, FoehnSignal.LIKELY))
        assertEquals("Possible south foehn", strings.sheetTitle(RidgeSide.NORTH, FoehnSignal.POSSIBLE))
        assertEquals("South foehn", strings.sheetTitle(RidgeSide.NORTH, null))
        // A day with likely and strong hours is marked, and so titled, by the strong ones.
        assertEquals(FoehnSignal.STRONG, foehnDayMark(listOf(FoehnSignal.LIKELY, FoehnSignal.STRONG)))
    }

    @Test
    fun eachDayOfTheSheetHasTheLikelyLimitOfItsMonth() {
        // Locarno, south of the ridge, where winter needs a larger difference for likely foehn.
        val place = requireNotNull(FoehnRegion.locate(46.17, 8.80))
        val limits = requireNotNull(place.zone.limits)
        val days = listOf("2026-10-31", "2026-11-01").mapIndexed { index, date ->
            FoehnDay(date, index, (0 until 24).map { FoehnPointHour(it, FoehnPointValues()) })
        }
        val chips = days.map { ForecastDayChipUiModel(title = it.date, subtitle = it.date, date = it.date) }

        val presentation = assertNotNull(
            buildForecastFoehn(FoehnState.Ready(place, days, fetchedAtMillis = 0, isStale = false), chips, 0),
        )

        assertEquals(
            listOf(limits.likelyHpa, limits.likelyWinterHpa),
            presentation.foehn.days.map { it.likelyHpa },
        )
        assertTrue(limits.likelyWinterHpa != limits.likelyHpa)
    }

    @Test
    fun outsideTheRegionAndWhileLoadingNothingIsShown() = runTest {
        val place = requireNotNull(FoehnRegion.locate(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE))

        assertNull(buildForecastFoehn(null, week, selectedDayIndex = 0))
        assertNull(buildForecastFoehn(FoehnState.Loading(place), week, selectedDayIndex = 0))
        // Munich is too far from the ridge: the repository has no state for it.
        val munich = FoehnRepository(
            store = InMemoryForecastCacheStore(),
            fetch = { error("No request outside the region") },
            enabled = flowOf(true),
            nowMillis = { nowMillis },
        ).observe(latitude = 48.137, longitude = 11.575).first()
        assertNull(munich)
        assertNull(buildForecastFoehn(munich, week, selectedDayIndex = 0))
    }

    @Test
    fun southOfTheRidgeTheNorthFoehnCounts() = runTest {
        // Locarno, south of the ridge in the Swiss sector.
        val presentation = assertNotNull(buildForecastFoehn(simulatedState(46.17, 8.80), week, selectedDayIndex = 3))

        assertEquals(RidgeSide.SOUTH, presentation.foehn.side)
        assertNull(presentation.dayChips[0].foehnMark)
        assertTrue(assertNotNull(presentation.dayChips[3].foehnMark).isLevel)
        assertNotNull(presentation.foehn.selectedDayHours)
    }

    @Test
    fun southTyrolShowsNorthFoehnWithThePairOfThePlace() = runTest {
        // Bolzano, beyond 40 km: on the fourth day the pressure alone decides.
        val bolzanoState = simulatedState(46.4983, 11.3548)
        val bolzano = assertNotNull(buildForecastFoehn(bolzanoState, week, selectedDayIndex = 3, weather = valley))

        assertEquals(RidgeSide.SOUTH, bolzano.foehn.side)
        assertEquals(FoehnSignal.LIKELY, bolzano.dayChips[3].foehnMark)
        assertEquals(FoehnSignal.LIKELY, bolzano.foehn.selectedDayMark)
        assertEquals(
            "Likely north foehn",
            englishForecastFoehnStrings.sheetTitle(bolzano.foehn.side, bolzano.foehn.selectedDayMark),
        )
        assertEquals("Bolzano" to "Innsbruck", bolzano.foehn.southPointName to bolzano.foehn.northPointName)
        assertEquals(ForecastFoehnNote.SOUTH_TYROL, bolzano.foehn.note)
        assertEquals(englishForecastFoehnStrings.southTyrolNote, englishForecastFoehnStrings.note(bolzano.foehn.note))
        // Today needs the temperatures, which are mixed in the simulation, but the pressure is southerly.
        assertNull(bolzano.dayChips[0].foehnMark)
        assertEquals(listOf(4.0, 4.0, 4.5, 4.5, 4.5), bolzano.foehn.days.map { it.likelyHpa })

        // Merano, 15 to 40 km: today and tomorrow need a gust at the place; the fourth day does not.
        val meranoState = simulatedState(46.6713, 11.1525)
        val merano = assertNotNull(buildForecastFoehn(meranoState, week, selectedDayIndex = 3, weather = valley))
        assertEquals(FoehnSignal.LIKELY, merano.dayChips[3].foehnMark)
        assertEquals(-6.5, merano.foehn.days[3].differencesHpa[12])

        // Without the height of the place no rule can be chosen: missing values on every day, and a note.
        val unknown = assertNotNull(buildForecastFoehn(bolzanoState, week, selectedDayIndex = 3))
        assertEquals(List(FOEHN_FORECAST_DAYS) { FoehnSignal.NO_DATA }, unknown.dayChips.take(5).map { it.foehnMark })
        assertEquals(ForecastFoehnNote.HEIGHT_UNKNOWN, unknown.foehn.note)
        assertEquals("No foehn data", englishForecastFoehnStrings.sheetTitle(RidgeSide.SOUTH, FoehnSignal.NO_DATA))
    }

    @Test
    fun atLaunchHeightSouthOfTheRidgeTheTitleNamesNoDirection() = runTest {
        // 2,000 m above Bolzano, a west wind with strong gusts today on a day of south foehn (Bolzano above Innsbruck).
        val state = simulatedState(46.4983, 11.3548)
        val today = week.first().date
        val gusty = (0..23).associateWith { FoehnPlaceHour(gustKmh = 45.0, windDirectionDeg = 270.0) }
        val launch = FoehnPlaceWeather(2_000.0, mapOf(today to gusty))
        val foehn = assertNotNull(buildForecastFoehn(state, week, selectedDayIndex = 0, weather = launch)).foehn

        assertEquals(FoehnSignal.LIKELY, foehn.selectedDayMark)
        assertEquals(ForecastFoehnNote.LAUNCH_HEIGHT, foehn.note)
        assertEquals(
            "Foehn likely",
            englishForecastFoehnStrings.sheetTitle(foehn.side, foehn.selectedDayMark, foehn.note),
        )
        assertEquals(englishForecastFoehnStrings.launchHeightNote, englishForecastFoehnStrings.note(foehn.note))
        val bands = foehn.days.first().let { listOf(it.possibleHpa, it.likelyHpa, it.strongHpa) }
        assertEquals(listOf(null, null, 8.0), bands)
    }

    @Test
    fun theRidgeZoneSouthOfTheRidgeShowsMeranoAndLandeckInWinterAndNothingInSummer() = runTest {
        // Sterzing, about 10 km south of the ridge, in July: no strip, no mark, even after a failed download.
        val sterzing = requireNotNull(FoehnRegion.locate(46.8967, 11.4306))
        val july = assertNotNull(buildForecastFoehn(simulatedState(46.8967, 11.4306), week, selectedDayIndex = 3))
        assertTrue(july.dayChips.all { it.foehnMark == null })
        assertNull(july.foehn.selectedDayHours)
        assertEquals(emptyList(), july.foehn.days)
        assertEquals("Merano" to "Landeck", july.foehn.southPointName to july.foehn.northPointName)
        val failed = assertNotNull(buildForecastFoehn(FoehnState.Unavailable(sterzing), week, selectedDayIndex = 0))
        assertTrue(failed.dayChips.all { it.foehnMark == null })

        // In January the same place has levels; the humidity at the place decides.
        val januaryWeek = week.map { it.copy(date = it.date.replace("2026-07-", "2027-01-")) }
        val days = januaryWeek.take(FOEHN_FORECAST_DAYS).mapIndexed { index, chip ->
            FoehnDay(
                chip.date,
                index,
                (0 until 24).map { hour ->
                    FoehnPointHour(hour, FoehnPointValues(mapOf("Landeck" to 1_015.0, "Merano" to 1_011.0)))
                },
            )
        }
        val state = FoehnState.Ready(sterzing, days, fetchedAtMillis = 0, isStale = false)
        val dryHours = (0..23).associateWith { FoehnPlaceHour(relativeHumidityPercent = 40.0) }
        val dry = FoehnPlaceWeather(948.0, mapOf(januaryWeek[0].date to dryHours))
        val january = assertNotNull(buildForecastFoehn(state, januaryWeek, selectedDayIndex = 0, weather = dry))
        assertEquals(FoehnSignal.LIKELY, january.dayChips[0].foehnMark)
        assertEquals(FoehnSignal.NO_DATA, january.dayChips[1].foehnMark, "no forecast of the place for that day")
        assertEquals(-4.0, january.foehn.days[0].differencesHpa[12])
    }

    @Test
    fun northTyrolHasTwoStepsAndNoLikelyBand() = runTest {
        val innsbruck = assertNotNull(buildForecastFoehn(simulatedState(47.2692, 11.4041), week, selectedDayIndex = 0))

        assertEquals(ForecastFoehnNote.TWO_STEPS, innsbruck.foehn.note)
        assertEquals(listOf(2.0, null, 6.0), innsbruck.foehn.days.first().limits)
        assertEquals(
            listOf(Triple(2.0, 6.0, FoehnSignal.POSSIBLE), Triple(6.0, Double.MAX_VALUE, FoehnSignal.STRONG)),
            levelBands(innsbruck.foehn.days.first()),
        )
        // The Bavarian mountains keep the first version, without a note.
        val brauneck = assertNotNull(buildForecastFoehn(simulatedState(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE), week, 0))
        assertNull(brauneck.foehn.note)
        assertEquals(3, levelBands(brauneck.foehn.days.first()).size)
    }

    @Test
    fun thePlaceWeatherComesFromTheForecastOfThePlace() {
        assertEquals(100.0, assertNotNull(relativeHumidityPercent(10.0, 10.0)), 1e-9)
        assertEquals(52.6, assertNotNull(relativeHumidityPercent(20.0, 10.0)), 0.2)
        assertNull(relativeHumidityPercent(null, 10.0))
    }

    @Test
    fun theLevelsHaveTheirOwnFills() {
        assertEquals(FoehnStripFill.DOTS, FoehnSignal.POSSIBLE.stripFill)
        assertEquals(FoehnStripFill.HATCH, FoehnSignal.LIKELY.stripFill)
        assertEquals(FoehnStripFill.SOLID, FoehnSignal.STRONG.stripFill)
        assertEquals(FoehnStripFill.NO_DATA, FoehnSignal.NO_DATA.stripFill)
        assertNull(FoehnSignal.NONE.stripFill)
        assertEquals(
            listOf(FoehnSignal.LIKELY, FoehnSignal.STRONG),
            FoehnSignal.entries.filter { it.hatchesThermals },
        )
        assertEquals(
            listOf(1, 2, 3, 0),
            listOf(FoehnSignal.POSSIBLE, FoehnSignal.LIKELY, FoehnSignal.STRONG, FoehnSignal.NO_DATA)
                .map(::foehnMarkBars),
        )
    }

    @Test
    fun onlyThermalsInLikelyAndStrongHoursAreHatched() {
        val signals = mapOf(
            9 to FoehnSignal.POSSIBLE,
            10 to FoehnSignal.LIKELY,
            11 to FoehnSignal.LIKELY,
            12 to FoehnSignal.STRONG,
            13 to FoehnSignal.NO_DATA,
            14 to FoehnSignal.STRONG,
        )
        val columns = signals.keys.sorted().map(::listOf)
        // No thermals at 11:00 and 14:00.
        val withThermals = setOf(0, 1, 3, 4)

        val hatched = foehnThermalHatchColumns(columns, signals) { it in withThermals }

        assertEquals(listOf(1 to FoehnSignal.LIKELY, 3 to FoehnSignal.STRONG), hatched)
    }

    @Test
    fun runsJoinEqualColumnsAndNarrowColumnsTakeTheStrongestHour() {
        val signals = mapOf(
            6 to FoehnSignal.NONE,
            7 to FoehnSignal.POSSIBLE,
            8 to FoehnSignal.POSSIBLE,
            9 to FoehnSignal.STRONG,
            10 to FoehnSignal.LIKELY,
            11 to FoehnSignal.NONE,
        )
        val hourColumns = signals.keys.sorted().map(::listOf)

        val runs = foehnStripRuns(hourColumns, signals)

        assertEquals(
            listOf(
                FoehnStripRun(1, 2, FoehnSignal.POSSIBLE),
                FoehnStripRun(3, 1, FoehnSignal.STRONG),
                FoehnStripRun(4, 1, FoehnSignal.LIKELY),
            ),
            runs,
        )
        assertEquals(
            "possible 07:00–09:00, strong 09:00–10:00, likely 10:00–11:00",
            foehnRunsText(runs, hourColumns, englishForecastFoehnStrings),
        )
        assertEquals(
            listOf(
                FoehnStripRun(0, 1, FoehnSignal.POSSIBLE),
                FoehnStripRun(1, 1, FoehnSignal.STRONG),
                FoehnStripRun(2, 1, FoehnSignal.LIKELY),
            ),
            foehnStripRuns(signals.keys.sorted().chunked(2), signals),
        )
    }

    private val ForecastFoehnDay.limits: List<Double?> get() = listOf(possibleHpa, likelyHpa, strongHpa)

    private companion object {
        const val BRAUNECK_LATITUDE = 47.66347
        const val BRAUNECK_LONGITUDE = 11.52365
        const val HOUR_MILLIS = 3_600_000L
        const val DAY_MILLIS = 86_400_000L
    }
}
