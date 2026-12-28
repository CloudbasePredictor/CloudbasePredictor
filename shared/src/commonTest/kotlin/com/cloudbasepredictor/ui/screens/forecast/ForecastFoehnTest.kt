package com.cloudbasepredictor.ui.screens.forecast

import com.cloudbasepredictor.data.foehn.FoehnDay
import com.cloudbasepredictor.data.foehn.FoehnPointHour
import com.cloudbasepredictor.data.foehn.FoehnRepository
import com.cloudbasepredictor.data.foehn.FoehnState
import com.cloudbasepredictor.data.foehn.simulatedFoehnPressureSeries
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.data.forecast.epochDayOfIsoDate
import com.cloudbasepredictor.data.forecast.isoDateOfEpochDay
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.domain.foehn.FOEHN_FORECAST_DAYS
import com.cloudbasepredictor.domain.foehn.FoehnProbability
import com.cloudbasepredictor.domain.foehn.FoehnPointValues
import com.cloudbasepredictor.domain.foehn.FoehnRegion
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.domain.foehn.RidgeSide
import com.cloudbasepredictor.ui.preview.ForecastFoehnPreviewData
import com.cloudbasepredictor.ui.screens.forecast.views.FoehnStripFill
import com.cloudbasepredictor.ui.screens.forecast.views.FoehnStripRun
import com.cloudbasepredictor.ui.screens.forecast.views.foehnRunsText
import com.cloudbasepredictor.ui.screens.forecast.views.foehnStripRuns
import com.cloudbasepredictor.ui.screens.forecast.views.foehnThermalHatchColumns
import com.cloudbasepredictor.ui.screens.forecast.views.hatchesThermals
import com.cloudbasepredictor.ui.screens.forecast.views.foehnStripGaps
import com.cloudbasepredictor.ui.screens.forecast.views.labelledRun
import com.cloudbasepredictor.ui.screens.forecast.views.stripFill
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

        // Dangerous today, possible tomorrow, none, none (north foehn is for the south side), missing values, none.
        assertEquals(listOf(true, true, false, false, true, false, false), shown)
    }

    @Test
    fun theDaysGetTheirStrongestLevelOrAQuestionMark() = runTest {
        val presentation = assertNotNull(
            buildForecastFoehn(simulatedState(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE), week, selectedDayIndex = 0),
        )

        assertEquals(
            listOf(FoehnSignal.STRONG, FoehnSignal.POSSIBLE, null, null, FoehnSignal.NO_DATA, null, null),
            presentation.dayChips.map { it.foehnMark },
        )
        assertEquals(week.map { it.date }, presentation.dayChips.map { it.date })
        // Far north of the ridge the data are too thin for a number: only the word stands.
        assertTrue(presentation.dayChips.all { it.foehnTenths == null })
        assertNull(presentation.foehn.selectedDayProbability)
        assertFalse(presentation.foehn.hasNumber)
        assertEquals("Dangerous foehn likely", presentation.foehn.stripLabel(englishForecastFoehnStrings))
        assertEquals(
            listOf("Dangerous foehn likely", "dangerous"),
            presentation.foehn.stripLabels(englishForecastFoehnStrings),
        )
    }

    @Test
    fun theHoursOfADayFollowTheLimitsOfThePlace() = runTest {
        val foehn = assertNotNull(
            buildForecastFoehn(simulatedState(BRAUNECK_LATITUDE, BRAUNECK_LONGITUDE), week, selectedDayIndex = 0),
        ).foehn
        val hours = assertNotNull(foehn.selectedDayHours)

        assertEquals(FOEHN_SHOWN_HOURS.toList(), hours.keys.sorted())
        assertEquals(FoehnSignal.NONE, hours[8])
        assertEquals(FoehnSignal.NONE, hours[10])
        assertEquals(FoehnSignal.POSSIBLE, hours[11])
        assertEquals(FoehnSignal.STRONG, hours[22])
        // Brauneck lies far north of the ridge, where the foehn often stays above the valley.
        assertEquals(RidgeSide.NORTH, foehn.side)
        assertTrue(foehn.oftenMissesValley)
        assertEquals(listOf(4.0, 8.5, 8.5), foehn.days.first().limits)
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

        assertEquals("Dangerous south foehn likely", strings.sheetTitle(RidgeSide.NORTH, FoehnSignal.STRONG))
        assertEquals("Likely north foehn", strings.sheetTitle(RidgeSide.SOUTH, FoehnSignal.LIKELY))
        assertEquals("Possible south foehn", strings.sheetTitle(RidgeSide.NORTH, FoehnSignal.POSSIBLE))
        assertEquals("South foehn", strings.sheetTitle(RidgeSide.NORTH, null))
        // A column with likely and strong hours is drawn as strong.
        assertEquals(FoehnSignal.STRONG, foehnStrongestSignal(listOf(FoehnSignal.LIKELY, FoehnSignal.STRONG)))
    }

    @Test
    fun theNumbersAreDaysOfTenNeverAPercent() {
        val strings = englishForecastFoehnStrings

        assertEquals("Foehn likely · 6 of 10", strings.dayLabel(FoehnSignal.LIKELY, 6))
        assertEquals("Foehn likely", strings.dayLabel(FoehnSignal.LIKELY, null))
        // Never "possible · 0 of 10": the word alone stands, on the chip too.
        assertEquals("Foehn possible", strings.dayLabel(FoehnSignal.POSSIBLE, 0))
        assertNull(FoehnProbability(foehnTenths = 0, dangerTenths = 0, dangerAboutHalf = false).labelTenths)
        assertEquals(4, FoehnProbability(foehnTenths = 4, dangerTenths = 0, dangerAboutHalf = false).labelTenths)
        assertNull(strings.dayLabel(null, 6))
        assertEquals("Foehn in the valley: on about 6 of 10 days like this", strings.valleyText(6))
        assertEquals(
            "Dangerous at the landing: on about 3 of 10 (gusts of 40 km/h or more)",
            strings.dangerText(3, aboutHalf = false, UnitPreset.METRIC_KMH.resolveDisplayUnits()),
        )
        val aboutHalf = strings.dangerText(7, aboutHalf = true, UnitPreset.METRIC_KMH.resolveDisplayUnits())
        assertTrue("about half" in aboutHalf, aboutHalf)
        listOf(
            englishForecastFoehnStrings.tenths,
            englishForecastFoehnStrings.valleyLine,
            englishForecastFoehnStrings.dangerLine,
        ).forEach { assertTrue(FOEHN_TENTHS_PLACEHOLDER in it && "%" !in it, it) }
    }

    @Test
    fun theDangerousGustsAreInTheChosenUnit() {
        val strings = englishForecastFoehnStrings
        val gusts = mapOf(
            UnitPreset.METRIC_KMH to "gusts of 40 km/h or more",
            UnitPreset.METRIC_MPS to "gusts of 11 m/s or more",
            UnitPreset.IMPERIAL to "gusts of 25 mph or more",
            UnitPreset.AVIATION to "gusts of 22 kt or more",
        )

        gusts.forEach { (preset, expected) ->
            val units = preset.resolveDisplayUnits()
            listOf(
                strings.dangerText(3, aboutHalf = false, units),
                strings.dangerText(5, aboutHalf = true, units),
                strings.ruleText("Bolzano", "Innsbruck", units),
            ).forEach { text -> assertTrue(expected in text && "{" !in text, "$preset: $text") }
        }
    }

    @Test
    fun aValleyNorthOfTheRidgeGetsTheNumbersOfItsZone() = runTest {
        // Innsbruck in July: dangerous foehn today, likely tomorrow morning.
        val innsbruck = assertNotNull(buildForecastFoehn(simulatedState(47.2692, 11.4041), week, selectedDayIndex = 1))

        assertTrue(innsbruck.foehn.hasNumber)
        assertEquals(listOf(7, 6, null, null, null, null, null), innsbruck.dayChips.map { it.foehnTenths })
        assertEquals(
            FoehnProbability(foehnTenths = 6, dangerTenths = 3, dangerAboutHalf = false),
            innsbruck.foehn.selectedDayProbability,
        )
        assertEquals("Foehn likely · 6 of 10", innsbruck.foehn.stripLabel(englishForecastFoehnStrings))
        // Shorter forms for a narrow strip.
        assertEquals(
            listOf("Foehn likely · 6 of 10", "likely · 6/10", "6/10"),
            innsbruck.foehn.stripLabels(englishForecastFoehnStrings),
        )
        // The simulated air is mixed through to Brenner: the limits of a day without cold air in the valley.
        assertEquals(listOf(2.5, 5.0, 7.5), innsbruck.foehn.days.first().limits)
        assertEquals(
            listOf(
                Triple(2.5, 5.0, FoehnSignal.POSSIBLE),
                Triple(5.0, 7.5, FoehnSignal.LIKELY),
                Triple(7.5, Double.MAX_VALUE, FoehnSignal.STRONG),
            ),
            levelBands(innsbruck.foehn.days.first()),
        )
        // At the top level the danger reads about half.
        val today = assertNotNull(buildForecastFoehn(simulatedState(47.2692, 11.4041), week, selectedDayIndex = 0))
        assertEquals(FoehnSignal.STRONG, today.foehn.selectedDayMark)
        assertEquals(true, today.foehn.selectedDayProbability?.dangerAboutHalf)
    }

    @Test
    fun theWordOfTheDayAndItsNumbersComeFromTheSameHours() {
        // Innsbruck in summer: 3 hPa all day, 9 hPa at 21:00, after 18 UTC. The day is "possible" with its number;
        // only the strip shows the evening hour as dangerous.
        fun state(dayHpa: Double): FoehnState = ForecastFoehnPreviewData.pressureDayState(
            ForecastFoehnPreviewData.innsbruck,
            today,
        ) { hour -> if (hour == 21) 9.0 else dayHpa }
        val strings = englishForecastFoehnStrings

        val evening = assertNotNull(buildForecastFoehn(state(dayHpa = 3.0), week, selectedDayIndex = 0))

        assertEquals(FoehnSignal.STRONG, evening.foehn.selectedDayHours?.get(21))
        assertEquals(FoehnSignal.POSSIBLE, evening.foehn.selectedDayMark)
        assertEquals(FoehnSignal.POSSIBLE, evening.dayChips.first().foehnMark)
        val tenths = assertNotNull(evening.foehn.selectedDayProbability).foehnTenths
        assertEquals(tenths, evening.dayChips.first().foehnTenths)
        assertFalse(evening.foehn.selectedDayProbability?.dangerAboutHalf == true)
        assertEquals("Foehn possible · $tenths of 10", evening.foehn.stripLabel(strings))
        assertEquals("Possible south foehn", strings.sheetTitle(evening.foehn.side, evening.foehn.selectedDayMark))

        // Below the lowest limit by day: no mark and no number, but the strip still shows the evening.
        val quiet = assertNotNull(buildForecastFoehn(state(dayHpa = 1.0), week, selectedDayIndex = 0))
        assertNull(quiet.foehn.selectedDayMark)
        assertNull(quiet.dayChips.first().foehnMark)
        assertNull(quiet.foehn.selectedDayProbability)
        assertNull(quiet.foehn.stripLabel(strings))
        assertEquals(FoehnSignal.STRONG, quiet.foehn.selectedDayHours?.get(21))
    }

    @Test
    fun theLabelOfTheStripStandsOnlyOnARunOfTheDaysLevel() {
        // 3 hPa by day, 9 hPa at 21:00 and 22:00: the label of the possible day goes on the possible run, never on
        // the dangerous evening.
        val state = ForecastFoehnPreviewData.pressureDayState(ForecastFoehnPreviewData.innsbruck, today) { hour ->
            if (hour >= 21) 9.0 else 3.0
        }
        val foehn = assertNotNull(buildForecastFoehn(state, week, selectedDayIndex = 0)).foehn
        val hours = assertNotNull(foehn.selectedDayHours)
        val columns = hours.keys.sorted().map(::listOf)
        val runs = foehnStripRuns(columns, hours)
        assertEquals(
            listOf(FoehnStripRun(0, 15, FoehnSignal.POSSIBLE), FoehnStripRun(15, 2, FoehnSignal.STRONG)),
            runs,
        )
        // In summer 06 to 18 UTC is 08 to 20 local.
        assertEquals(8..20, foehn.selectedDayLevelHours)
        val labelled = labelledRun(runs, columns, foehn.selectedDayMark, foehn.selectedDayLevelHours)
        assertEquals(FoehnStripRun(0, 15, FoehnSignal.POSSIBLE), labelled)

        // A run of the day's level outside its hours, or of another level, does not carry it.
        val evening = listOf(FoehnStripRun(0, 2, FoehnSignal.POSSIBLE), FoehnStripRun(15, 2, FoehnSignal.STRONG))
        assertNull(labelledRun(evening, columns, FoehnSignal.POSSIBLE, 8..20))
        assertNull(labelledRun(evening, columns, FoehnSignal.LIKELY, 8..20))
        assertNull(labelledRun(runs, columns, null, 8..20))
    }

    @Test
    fun aDayOf0Of10ShowsTheWordAloneOnTheChipAndTheStrip() {
        // Innsbruck in January at 2.5 hPa with cold air in the valley: possible, and foehn came on 0 of 10 such
        // winter days.
        val innsbruck = ForecastFoehnPreviewData.innsbruck
        val state = ForecastFoehnPreviewData.pressureDayState(innsbruck, "2027-01-12", coldAirInTheValley = true) {
            2.5
        }
        val chips = listOf(ForecastDayChipUiModel(title = "Tue", subtitle = "12 Jan", date = "2027-01-12"))

        val presentation = assertNotNull(buildForecastFoehn(state, chips, selectedDayIndex = 0))

        assertEquals(0, presentation.foehn.selectedDayProbability?.foehnTenths)
        assertEquals(FoehnSignal.POSSIBLE, presentation.dayChips.single().foehnMark)
        assertNull(presentation.dayChips.single().foehnTenths)
        assertEquals("Foehn possible", presentation.foehn.stripLabel(englishForecastFoehnStrings))
        assertEquals(
            listOf("Foehn possible", "possible"),
            presentation.foehn.stripLabels(englishForecastFoehnStrings),
        )
    }

    @Test
    fun northOfTheRidgeWinterShowsPossibleAtMost() {
        val place = requireNotNull(FoehnRegion.locate(47.2692, 11.4041))
        val days = listOf("2026-10-31", "2026-11-01").mapIndexed { index, date ->
            FoehnDay(date, index, (0 until 24).map { FoehnPointHour(it, FoehnPointValues()) })
        }
        val chips = days.map { ForecastDayChipUiModel(title = it.date, subtitle = it.date, date = it.date) }

        val presentation = assertNotNull(
            buildForecastFoehn(FoehnState.Ready(place, days, fetchedAtMillis = 0, isStale = false), chips, 0),
        )

        assertEquals(listOf(6.0, null), presentation.foehn.days.map { it.likelyHpa })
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
    fun southTyrolShowsDryNorthFoehnWithTheSectorPair() = runTest {
        val bolzano = assertNotNull(buildForecastFoehn(simulatedState(46.4983, 11.3548), week, selectedDayIndex = 3))

        assertEquals(RidgeSide.SOUTH, bolzano.foehn.side)
        assertEquals(FoehnSignal.LIKELY, bolzano.dayChips[3].foehnMark)
        assertEquals(
            "Likely north foehn",
            englishForecastFoehnStrings.sheetTitle(bolzano.foehn.side, bolzano.foehn.selectedDayMark),
        )
        assertEquals("Bolzano" to "Innsbruck", bolzano.foehn.southPointName to bolzano.foehn.northPointName)
        assertEquals(-7.5, bolzano.foehn.days[3].differencesHpa[12])
        assertNotNull(bolzano.foehn.selectedDayProbability)
        // South foehn days are for the north side.
        assertNull(bolzano.dayChips[0].foehnMark)

        // Sterzing, near the ridge, has levels all year now, from the same pair.
        val sterzing = assertNotNull(buildForecastFoehn(simulatedState(46.8967, 11.4306), week, selectedDayIndex = 3))
        assertEquals(FoehnSignal.LIKELY, sterzing.dayChips[3].foehnMark)
        assertEquals("Bolzano" to "Innsbruck", sterzing.foehn.southPointName to sterzing.foehn.northPointName)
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
            "possible 07:00–09:00, dangerous 09:00–10:00, likely 10:00–11:00",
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
        // The label of the day stands on the longest run of the day's level.
        fun labelled(level: FoehnSignal) = labelledRun(runs, hourColumns, level, hours = null)
        assertEquals(FoehnStripRun(3, 1, FoehnSignal.STRONG), labelled(FoehnSignal.STRONG))
        assertEquals(FoehnStripRun(1, 2, FoehnSignal.POSSIBLE), labelled(FoehnSignal.POSSIBLE))
        val missing = listOf(FoehnStripRun(0, 3, FoehnSignal.NO_DATA))
        assertNull(labelledRun(missing, hourColumns, FoehnSignal.NO_DATA, hours = null))
        // A label that fits no run can stand in the free part of the strip.
        assertEquals(listOf(0..0, 5..5), foehnStripGaps(runs, columnCount = 6))
        assertEquals(listOf(0..9), foehnStripGaps(emptyList(), columnCount = 10))
    }

    private val ForecastFoehnDay.limits: List<Double?> get() = listOf(possibleHpa, likelyHpa, strongHpa)

    private companion object {
        const val BRAUNECK_LATITUDE = 47.66347
        const val BRAUNECK_LONGITUDE = 11.52365
        const val HOUR_MILLIS = 3_600_000L
        const val DAY_MILLIS = 86_400_000L
    }
}
