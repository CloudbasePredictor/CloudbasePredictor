package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.model.ForecastModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ModelRunTest {
    @Test
    fun theMembersFollowTheRegionAndStartWithTheKeyModel() {
        fun members(model: ForecastModel, latitude: Double, longitude: Double) =
            memberModelsFor(model, latitude, longitude)
        val global = listOf(KeyModel.ICON_GLOBAL, KeyModel.ICON_GLOBAL_EPS)
        val europe = listOf(KeyModel.ICON_EU, KeyModel.ICON_EU_EPS) + global
        val alps = listOf(KeyModel.ICON_D2, KeyModel.ICON_D2_RUC) + europe
        assertEquals(alps, members(ForecastModel.ICON_SEAMLESS, 47.66, 11.52))
        assertEquals(europe, members(ForecastModel.ICON_SEAMLESS, 40.4, -3.7))
        assertEquals(global, members(ForecastModel.ICON_SEAMLESS, -33.9, 18.4))
        // Regional models feed GFS in North America: Denver, Anchorage, Honolulu, San Juan.
        for ((latitude, longitude) in listOf(40.0 to -105.0, 61.2 to -149.9, 21.3 to -157.9, 18.4 to -66.1)) {
            assertEquals(null, members(ForecastModel.GFS_SEAMLESS, latitude, longitude))
        }
        assertEquals(
            listOf(KeyModel.GFS, KeyModel.GFS_SURFACE, KeyModel.GEFS_025, KeyModel.GEFS_05),
            members(ForecastModel.GFS_SEAMLESS, 47.66, 11.52),
        )
        assertEquals(
            listOf(KeyModel.AROME_HD, KeyModel.AROME, KeyModel.AROME_HD_15_MINUTES, KeyModel.AROME_15_MINUTES),
            members(ForecastModel.METEOFRANCE_AROME, 45.9, 6.1),
        )
        // The members of best match are not published.
        assertEquals(null, members(ForecastModel.BEST_MATCH, 47.66, 11.52))
        for (model in ForecastModel.entries) {
            for ((latitude, longitude) in listOf(47.66 to 11.52, 40.4 to -3.7, -33.9 to 18.4)) {
                val first = members(model, latitude, longitude)?.first() ?: continue
                assertEquals(keyModelFor(model, latitude, longitude), first)
            }
        }
    }

    @Test
    fun blendsTakeTheirFinestMemberAtThePlace() {
        assertEquals(KeyModel.ICON_D2, keyModelFor(ForecastModel.ICON_SEAMLESS, BRAUNECK.first, BRAUNECK.second))
        assertEquals(KeyModel.ICON_EU, keyModelFor(ForecastModel.ICON_SEAMLESS, LISBON.first, LISBON.second))
        assertEquals(KeyModel.ICON_GLOBAL, keyModelFor(ForecastModel.ICON_SEAMLESS, DENVER.first, DENVER.second))

        assertEquals(KeyModel.ICON_D2, keyModelFor(ForecastModel.BEST_MATCH, BRAUNECK.first, BRAUNECK.second))
        assertEquals(KeyModel.AROME_HD, keyModelFor(ForecastModel.BEST_MATCH, PERPIGNAN.first, PERPIGNAN.second))
        assertEquals(KeyModel.ICON_EU, keyModelFor(ForecastModel.BEST_MATCH, LISBON.first, LISBON.second))
        // Elsewhere the global run stands in as an estimate.
        assertEquals(KeyModel.ICON_GLOBAL, keyModelFor(ForecastModel.BEST_MATCH, DENVER.first, DENVER.second))

        assertEquals(KeyModel.GFS, keyModelFor(ForecastModel.GFS_SEAMLESS, DENVER.first, DENVER.second))
    }

    @Test
    fun bestMatchTakesIconD2InCentralEuropeAndAromeHdInFrance() {
        val centralEurope = mapOf(
            "Cologne" to (50.94 to 6.96),
            "Brussels" to (50.85 to 4.35),
            "Luxembourg" to (49.61 to 6.13),
            "Bern" to (46.95 to 7.44),
            "Sion" to (46.23 to 7.36),
            "Verbier" to (46.10 to 7.23),
        )
        centralEurope.forEach { (name, place) ->
            assertEquals(KeyModel.ICON_D2, keyModelFor(ForecastModel.BEST_MATCH, place.first, place.second), name)
        }
        val restOfFrance = mapOf(
            "Paris" to (48.86 to 2.35),
            "Lyon" to (45.76 to 4.84),
            "Chamonix" to (45.92 to 6.87),
            "Annecy" to ANNECY,
            "Nice" to (43.70 to 7.27),
            // South of the Central Europe box, in the AROME HD domain.
            "Aosta" to (45.74 to 7.32),
            "Perpignan" to PERPIGNAN,
            "Brest" to (48.39 to -4.49),
            "Ajaccio" to (41.92 to 8.74),
            "Bastia" to (42.70 to 9.45),
        )
        restOfFrance.forEach { (name, place) ->
            assertEquals(KeyModel.AROME_HD, keyModelFor(ForecastModel.BEST_MATCH, place.first, place.second), name)
        }
    }

    @Test
    fun singleModelsTakeTheirOwnMetadataWherever() {
        val expected = mapOf(
            ForecastModel.ECMWF_IFS to "ecmwf_ifs025",
            ForecastModel.METEOFRANCE_AROME to "meteofrance_arome_france_hd",
            ForecastModel.METEOFRANCE_ARPEGE to "meteofrance_arpege_europe",
            ForecastModel.ICON_D2 to "dwd_icon_d2",
            ForecastModel.ICON_EU to "dwd_icon_eu",
            ForecastModel.ICON_GLOBAL to "dwd_icon",
        )
        expected.forEach { (model, metaPath) ->
            assertEquals(metaPath, keyModelFor(model, DENVER.first, DENVER.second).metaPath, model.name)
            assertEquals(metaPath, keyModelFor(model, BRAUNECK.first, BRAUNECK.second).metaPath, model.name)
        }
        KeyModel.entries.forEach { assertEquals(it, KeyModel.fromMetaPath(it.metaPath)) }
    }

    @Test
    fun theComponentModelIsNamedOnlyForBlends() {
        val run = run(KeyModel.ICON_D2, initialisedAt = 0)

        assertEquals("ICON D2", run.componentNameFor(ForecastModel.ICON_SEAMLESS))
        assertEquals("ICON D2", run.componentNameFor(ForecastModel.BEST_MATCH))
        assertNull(run.componentNameFor(ForecastModel.ICON_D2))
    }

    @Test
    fun theNextRunIsExpectedOneIntervalAndTheObservedDelayLater() {
        // ICON D2 21:00 UTC came at 22:48; 00:00 should come at 01:48, plus the margin.
        val run = run(KeyModel.ICON_D2, initialisedAt = 21 * HOUR, availableAfter = 108 * MINUTE)

        assertEquals(24 * HOUR + 108 * MINUTE + MODEL_RUN_MARGIN_MILLIS, run.nextRunExpectedAtMillis(23 * HOUR))
    }

    @Test
    fun aLateRunIsWaitedForAfterTheDownload() {
        val run = run(KeyModel.ICON_D2, initialisedAt = 21 * HOUR, availableAfter = 108 * MINUTE)
        val fetchedAt = 27 * HOUR

        assertEquals(fetchedAt + MODEL_RUN_MARGIN_MILLIS, run.nextRunExpectedAtMillis(fetchedAt))
        assertEquals(
            fetchedAt + MODEL_RUN_MARGIN_MILLIS,
            forecastExpiresAtMillis(hourlyData = null, fetchedAtMillis = fetchedAt, ForecastModel.ICON_D2, run),
        )
    }

    @Test
    fun todayAndTomorrowAreOutdatedOnceTheNextRunIsDue() {
        val run = run(KeyModel.ICON_D2, initialisedAt = 21 * HOUR, availableAfter = 108 * MINUTE)
        val fetchedAt = 23 * HOUR
        val expiresAt = forecastExpiresAtMillis(null, fetchedAt, ForecastModel.ICON_SEAMLESS, run)
        val due = run.nextRunExpectedAtMillis(fetchedAt)

        listOf(0, 1).forEach { day ->
            assertFalse(isForecastOutdated(due - 1, fetchedAt, expiresAt, run, dayIndex = day))
            assertTrue(isForecastOutdated(due, fetchedAt, expiresAt, run, dayIndex = day))
        }
    }

    @Test
    fun laterDaysAreOutdatedOnlyOnceTheRunIsADayOld() {
        val run = run(KeyModel.ICON_D2, initialisedAt = 21 * HOUR, availableAfter = 108 * MINUTE)
        val fetchedAt = 23 * HOUR
        val expiresAt = forecastExpiresAtMillis(null, fetchedAt, ForecastModel.ICON_SEAMLESS, run)
        val dayOld = 21 * HOUR + LATER_DAYS_MAX_RUN_AGE_MILLIS

        val due = run.nextRunExpectedAtMillis(fetchedAt)
        assertFalse(isForecastOutdated(due, fetchedAt, expiresAt, run, dayIndex = 2))
        assertFalse(isForecastOutdated(dayOld - 1, fetchedAt, expiresAt, run, dayIndex = 2))
        assertTrue(isForecastOutdated(dayOld, fetchedAt, expiresAt, run, dayIndex = 2))
        assertTrue(isForecastOutdated(dayOld, fetchedAt, expiresAt, run, dayIndex = 6))
    }

    @Test
    fun withoutARunEveryDayAgesByTheDownloadTime() {
        val fetchedAt = 23 * HOUR + 10 * MINUTE
        val expiresAt = forecastExpiresAtMillis(null, fetchedAt, ForecastModel.ICON_SEAMLESS)

        assertEquals(24 * HOUR, expiresAt)
        listOf(0, 2, 6).forEach { day ->
            assertFalse(isForecastOutdated(expiresAt - 1, fetchedAt, expiresAt, modelRun = null, dayIndex = day))
            assertTrue(isForecastOutdated(expiresAt, fetchedAt, expiresAt, modelRun = null, dayIndex = day))
        }
    }

    @Test
    fun aDownloadFromAClockThatWasAheadIsOutdatedForEveryDay() {
        val run = run(KeyModel.ICON_D2, initialisedAt = 21 * HOUR, availableAfter = 108 * MINUTE)
        val fetchedAt = 30 * HOUR
        val now = 23 * HOUR

        assertTrue(isForecastOutdated(now, fetchedAt, expiresAtMillis = Long.MAX_VALUE, run, dayIndex = 0))
        assertTrue(isForecastOutdated(now, fetchedAt, expiresAtMillis = Long.MAX_VALUE, run, dayIndex = 3))
    }

    @Test
    fun aStalledModelDoesNotMarkAFreshDownloadOutdated() {
        // The last ICON D2 run is 30 h old at the download: no newer run can be told from it.
        val run = run(KeyModel.ICON_D2, initialisedAt = 0, availableAfter = 108 * MINUTE)
        val fetchedAt = 30 * HOUR
        val expiresAt = forecastExpiresAtMillis(null, fetchedAt, ForecastModel.ICON_SEAMLESS, run)

        assertFalse(run.fitsDownloadAt(fetchedAt))
        assertEquals(nextExpectedModelUpdateMillis(fetchedAt, ForecastModel.ICON_SEAMLESS), expiresAt)
        listOf(0, 2, 6).forEach { day ->
            assertFalse(isForecastOutdated(fetchedAt + MINUTE, fetchedAt, expiresAt, run, dayIndex = day))
            assertTrue(isForecastOutdated(expiresAt, fetchedAt, expiresAt, run, dayIndex = day))
        }
    }

    @Test
    fun laterDaysOfADownloadCloseToTheDayLimitStayFreshForTheMargin() {
        // A run twice a day, 00:00 came at 10:00 and was downloaded at 23:50, ten minutes before it is a day old.
        val run = ModelRun(KeyModel.ECMWF_IFS, 0, availableAtMillis = 10 * HOUR, updateIntervalMillis = 12 * HOUR)
        val fetchedAt = 23 * HOUR + 50 * MINUTE
        val expiresAt = forecastExpiresAtMillis(null, fetchedAt, ForecastModel.ECMWF_IFS, run)

        assertFalse(isForecastOutdated(fetchedAt + 20 * MINUTE, fetchedAt, expiresAt, run, dayIndex = 2))
        assertTrue(
            isForecastOutdated(fetchedAt + MODEL_RUN_MARGIN_MILLIS, fetchedAt, expiresAt, run, dayIndex = 2),
        )
    }

    @Test
    fun aClockFarOffTheRunFallsBackToTheDownloadTime() {
        val run = run(KeyModel.ICON_D2, initialisedAt = 21 * HOUR, availableAfter = 108 * MINUTE)
        val clockTwoDaysAhead = 23 * HOUR + 48 * HOUR
        val clockBehind = 21 * HOUR

        listOf(clockTwoDaysAhead, clockBehind).forEach { fetchedAt ->
            assertFalse(run.fitsDownloadAt(fetchedAt))
            val expiresAt = forecastExpiresAtMillis(null, fetchedAt, ForecastModel.ICON_SEAMLESS, run)
            assertEquals(nextExpectedModelUpdateMillis(fetchedAt, ForecastModel.ICON_SEAMLESS), expiresAt)
            // The device keeps its clock: the forecast stays fresh until it expires, with no reload at once.
            assertFalse(isForecastOutdated(fetchedAt + MINUTE, fetchedAt, expiresAt, run, dayIndex = 0))
            assertFalse(isForecastOutdated(fetchedAt + MINUTE, fetchedAt, expiresAt, run, dayIndex = 3))
        }
        assertTrue(run.fitsDownloadAt(23 * HOUR))
    }

    @Test
    fun iconEuAndAromeUpdateEveryThreeHours() {
        assertEquals(3 * HOUR, ForecastModel.ICON_EU.updateIntervalMillis)
        assertEquals(3 * HOUR, ForecastModel.METEOFRANCE_AROME.updateIntervalMillis)
    }

    @Test
    fun aSavedRecordWithARunExpiresWhenTheNextRunIsDue() {
        val run = run(KeyModel.ECMWF_IFS, initialisedAt = 12 * HOUR, availableAfter = 530 * MINUTE)
        val fetchedAt = 21 * HOUR
        val record = ForecastCacheRecord(
            placeId = "p",
            requestedModelApiName = ForecastModel.ECMWF_IFS.apiName,
            resolvedModelApiName = ForecastModel.ECMWF_IFS.apiName,
            forecastDays = 1,
            hourlyDataJson = "{}",
            fetchedAtMillis = fetchedAt,
            nextExpectedUpdateMillis = nextExpectedRunMillis(fetchedAt, ForecastModel.ECMWF_IFS, run),
            modelRun = run,
        )

        assertEquals(12 * HOUR + 6 * HOUR + 530 * MINUTE + MODEL_RUN_MARGIN_MILLIS, record.nextExpectedUpdateMillis)
        // A record from before the run was saved keeps the guess from the download time.
        assertEquals(
            nextExpectedModelUpdateMillis(fetchedAt, ForecastModel.ECMWF_IFS),
            nextExpectedRunMillis(fetchedAt, ForecastModel.ECMWF_IFS, modelRun = null),
        )
    }

    private fun run(keyModel: KeyModel, initialisedAt: Long, availableAfter: Long = 2 * HOUR) = ModelRun(
        keyModel = keyModel,
        initialisedAtMillis = initialisedAt,
        availableAtMillis = initialisedAt + availableAfter,
        updateIntervalMillis = if (keyModel == KeyModel.ICON_D2) 3 * HOUR else 6 * HOUR,
    )

    private companion object {
        const val MINUTE = 60_000L
        const val HOUR = 60 * MINUTE
        val BRAUNECK = 47.66 to 11.52
        val ANNECY = 45.9 to 6.13
        val PERPIGNAN = 42.70 to 2.90
        val LISBON = 38.72 to -9.14
        val DENVER = 39.74 to -104.99
    }
}
