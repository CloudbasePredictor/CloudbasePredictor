package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.foehn.FoehnDay
import com.cloudbasepredictor.data.foehn.FoehnHour
import com.cloudbasepredictor.data.foehn.FoehnRepository
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.foehn.simulatedFoehnPressureSeries
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.data.forecast.epochDayOfIsoDate
import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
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
        assertEquals(listOf(2.0, 4.0, 8.0), listOf(foehn.possibleHpa, foehn.days.first().likelyHpa, foehn.strongHpa))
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
        val limits = place.zone.limits
        val days = listOf("2026-10-31", "2026-11-01").map { date ->
            FoehnDay(date, (0 until 24).map { FoehnHour(it, 1.0, FoehnSignal.NONE) })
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

    private companion object {
        const val BRAUNECK_LATITUDE = 47.66347
        const val BRAUNECK_LONGITUDE = 11.52365
        const val HOUR_MILLIS = 3_600_000L
        const val DAY_MILLIS = 86_400_000L
    }
}
