package com.cloudbasepredictor.data.foehn

import com.cloudbasepredictor.data.forecast.ForecastCacheRecord
import com.cloudbasepredictor.data.forecast.InMemoryForecastCacheStore
import com.cloudbasepredictor.data.remote.OpenMeteoCallBudget
import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.remote.UnaskedLoad
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.domain.foehn.FoehnSector
import com.cloudbasepredictor.domain.foehn.FoehnSignal
import com.cloudbasepredictor.domain.foehn.FoehnZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import kotlinx.io.IOException

class FoehnRepositoryTest {
    private val store = InMemoryForecastCacheStore()
    private val enabled = MutableStateFlow(true)
    private val requests = mutableListOf<FoehnSector>()
    private val unasked = mutableListOf<Boolean>()
    private var now = DECEMBER_24_10_H
    private var difference = 2.5
    private var humidity = 30.0
    private var failure: Exception? = null
    private var answerDelayMillis = 0L

    private fun TestScope.repository(nowMillis: () -> Long = { now }) = FoehnRepository(
        store = store,
        fetch = { sector ->
            requests += sector
            unasked += currentCoroutineContext()[UnaskedLoad] != null
            delay(answerDelayMillis)
            failure?.let { throw it }
            series(sector, difference)
        },
        enabled = enabled,
        nowMillis = nowMillis,
        timeSource = testTimeSource,
    )

    @Test
    fun placesOfTheRegionAskForTheirSectorAndGetAState() = runTest {
        listOf(
            Triple("Brauneck", BRAUNECK, FoehnSector.TYROL),
            Triple("Innsbruck", INNSBRUCK, FoehnSector.TYROL),
            Triple("Altdorf", ALTDORF, FoehnSector.SWISS),
            Triple("Locarno", LOCARNO, FoehnSector.SWISS),
        ).forEach { (name, point, sector) ->
            requests.clear()
            store.deleteAll()

            val states = repository().observe(point.first, point.second).take(2).toList()

            assertIs<FoehnState.Loading>(states.first(), name)
            val ready = assertIs<FoehnState.Ready>(states.last(), name)
            assertEquals(sector, ready.place.sector, name)
            assertEquals(listOf(sector), requests, name)
        }
    }

    @Test
    fun onlyTheRenewalOfAnAnswerThatCanBeShownIsALoadNobodyAskedFor() = runTest {
        failure = IOException("offline")
        repository().observe(INNSBRUCK.first, INNSBRUCK.second).take(2).toList()
        failure = null
        repository().observe(INNSBRUCK.first, INNSBRUCK.second).take(2).toList()
        now += 6 * HOUR_MILLIS
        repository().observe(INNSBRUCK.first, INNSBRUCK.second).first { requests.size == 3 }
        now += 80 * HOUR_MILLIS
        repository().observe(INNSBRUCK.first, INNSBRUCK.second).first { requests.size == 4 }

        assertEquals(listOf(false, false, true, false), unasked)
    }

    @Test
    fun placesOutsideTheRegionAskForNothingAndHaveNoState() = runTest {
        listOf(COLOMBIA, MUNICH, TRENTO, CHAMONIX).forEach { point ->
            assertEquals(listOf(null), repository().observe(point.first, point.second).toList(), "$point")
        }
        assertEquals(emptyList(), requests)
    }

    @Test
    fun switchOffSendsNoRequestAndHidesTheState() = runTest {
        enabled.value = false

        assertNull(repository().observe(INNSBRUCK.first, INNSBRUCK.second).first())
        assertEquals(emptyList(), requests)

        enabled.value = true
        val state = repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled()

        assertIs<FoehnState.Ready>(state)
        assertEquals(listOf(FoehnSector.TYROL), requests)
    }

    @Test
    fun turningTheSwitchOffWhileShownHidesTheState() = runTest {
        val repository = repository()
        val states = mutableListOf<FoehnState?>()
        val flow = repository.observe(INNSBRUCK.first, INNSBRUCK.second)

        flow.take(2).toList(states)
        enabled.value = false
        states += flow.first()

        assertIs<FoehnState.Ready>(states[1])
        assertNull(states[2])
    }

    @Test
    fun placesOfASectorShareOneRequest() = runTest {
        val repository = repository()

        repository.observe(INNSBRUCK.first, INNSBRUCK.second).settled()
        repository.observe(BRAUNECK.first, BRAUNECK.second).settled()

        assertEquals(listOf(FoehnSector.TYROL), requests)
    }

    @Test
    fun levelsCoverTodayAndTheNextFourDays() = runTest {
        val ready = assertIs<FoehnState.Ready>(repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled())

        assertEquals(
            listOf("2026-12-24", "2026-12-25", "2026-12-26", "2026-12-27", "2026-12-28"),
            ready.days.map { it.date },
        )
        assertEquals(FoehnZone.NORTH_VALLEY, ready.place.zone)
        // North of the ridge in winter "possible" is the highest level.
        assertEquals(FoehnSignal.POSSIBLE, ready.signalAt("2026-12-24", 14))
        assertEquals(2.5, ready.levelDays()[0].hours[14].pressureDifferenceHpa)
        assertEquals(ready.levelDays()[0].probability, ready.levelDays()[4].probability, "all five days alike")
        assertNull(ready.signalAt("2026-12-29", 14), "a sixth day has no levels")
        assertFalse(ready.isStale)
    }

    @Test
    fun aMissingValueIsNoData() = runTest {
        val repository = FoehnRepository(
            store = store,
            fetch = { sector ->
                val full = series(sector, 2.5)
                full.copy(
                    hours = full.hours
                        .filterNot { it.date == "2026-12-25" && it.hour == 3 }
                        .map {
                            if (it.date == "2026-12-24" && it.hour == 15) {
                                val pressure = it.pressureHpa.mapIndexed { index, value -> value.takeIf { index != 1 } }
                                it.copy(pressureHpa = pressure)
                            } else {
                                it
                            }
                        },
                )
            },
            enabled = enabled,
            nowMillis = { now },
        )

        val ready = assertIs<FoehnState.Ready>(repository.observe(INNSBRUCK.first, INNSBRUCK.second).settled())

        assertEquals(FoehnSignal.NO_DATA, ready.signalAt("2026-12-24", 15))
        assertNull(ready.levelDays()[0].hours[15].pressureDifferenceHpa)
        assertEquals(FoehnSignal.NO_DATA, ready.signalAt("2026-12-25", 3), "an hour missing from the answer")
    }

    @Test
    fun theWinterTableFollowsTheDateOfTheDay() = runTest {
        difference = 6.5

        val december = assertIs<FoehnState.Ready>(repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled())
        store.deleteAll()
        now = JUNE_15_11_H
        val june = assertIs<FoehnState.Ready>(repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled())

        assertEquals(FoehnSignal.POSSIBLE, december.signalAt("2026-12-24", 12))
        assertEquals(FoehnSignal.LIKELY, june.signalAt("2026-06-15", 12))
        val winter = requireNotNull(december.levelDays()[0].probability)
        val summer = requireNotNull(june.levelDays()[0].probability)
        assertTrue(winter.foehnTenths < summer.foehnTenths, "fewer foehn days in the valley in winter")
    }

    @Test
    fun theSavedAnswerOpensInANewSessionWithoutARequest() = runTest {
        repository().observe(ALTDORF.first, ALTDORF.second).settled()
        requests.clear()
        failure = IOException("offline")

        val ready = assertIs<FoehnState.Ready>(repository().observe(LOCARNO.first, LOCARNO.second).settled())

        assertEquals(emptyList(), requests)
        assertFalse(ready.isStale)
        assertEquals(DECEMBER_24_10_H, ready.fetchedAtMillis)
        assertEquals(24, ready.days[0].hours.size)
    }

    @Test
    fun anAnswerSavedWithOtherPointsIsAskedForAgain() = runTest {
        repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled()
        // The first version saved Bolzano and Innsbruck without the humidity.
        val saved = requireNotNull(store.read("foehn:bolzano-innsbruck", "icon_seamless"))
        store.upsert(
            saved.copy(
                hourlyDataJson = """{"sectorKey":"bolzano-innsbruck","hours":[{"date":"2026-12-24","hour":0,""" +
                    """"southHpa":1016.0,"northHpa":1015.0}]}""",
            ),
        )
        requests.clear()

        val ready = assertIs<FoehnState.Ready>(repository().observe(BOLZANO.first, BOLZANO.second).settled())

        assertEquals(listOf(FoehnSector.TYROL), requests)
        assertEquals(24, ready.days[0].hours.size)
    }

    @Test
    fun southOfTheRidgeDryAirAtTheSouthPointGivesTheDryTable() = runTest {
        difference = -8.0

        val dry = assertIs<FoehnState.Ready>(repository().observe(BOLZANO.first, BOLZANO.second).settled())
        store.deleteAll()
        humidity = 80.0
        val moist = assertIs<FoehnState.Ready>(repository().observe(BOLZANO.first, BOLZANO.second).settled())

        assertEquals(FoehnZone.TYROL_SOUTH_FAR, dry.place.zone)
        assertEquals(-8.0, dry.levelDays()[0].hours[12].pressureDifferenceHpa)
        assertEquals(FoehnSignal.LIKELY, dry.signalAt("2026-12-24", 12))
        assertEquals(FoehnSignal.POSSIBLE, moist.signalAt("2026-12-24", 12), "moist days stay possible")
        assertTrue(
            requireNotNull(dry.levelDays()[0].probability).foehnTenths >
                requireNotNull(moist.levelDays()[0].probability).foehnTenths,
        )
    }

    @Test
    fun aCurrentSavedAnswerIsShownWithoutLoading() = runTest {
        repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled()

        val first = repository().observe(BRAUNECK.first, BRAUNECK.second).first()

        assertIs<FoehnState.Ready>(first)
        assertEquals(1, requests.size)
    }

    @Test
    fun whileShownTheDaysMoveOnAtMidnightAndExpiredAnswersAreAskedForAgain() = runTest {
        val repository = FoehnRepository(
            store = store,
            fetch = { sector ->
                requests += sector
                series(sector, difference)
            },
            enabled = enabled,
            nowMillis = { DECEMBER_24_10_H + testScheduler.currentTime },
        )
        val states = mutableListOf<FoehnState?>()
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).toList(states) }
        runCurrent()
        assertEquals("2026-12-24", assertIs<FoehnState.Ready>(states.last()).days.first().date)

        advanceTimeBy(3 * HOUR_MILLIS + 1)
        runCurrent()
        assertEquals(2, requests.size, "the next icon run after 12 UTC is asked for")

        advanceTimeBy(12 * HOUR_MILLIS)
        runCurrent()
        assertEquals("2026-12-25", assertIs<FoehnState.Ready>(states.last()).days.first().date)
        assertEquals(1, states.count { it is FoehnState.Loading }, "only the first answer shows loading")
    }

    // The wall clock jumps 4 hours while the wait for the next run is on, as after a sleep of the device or the tab: a
    // delay stands still meanwhile. Within a minute the answer is asked for again, whether the run was due in seconds,
    // minutes or hours: just before 18 UTC, at it or just after.
    @Test
    fun afterASleepTenMinutesBeforeARunTheRunIsAskedFor() = sleepAcrossTheRunOf18Utc(minutesFrom18 = -10)

    @Test
    fun afterASleepFiveMinutesBeforeARunTheRunIsAskedFor() = sleepAcrossTheRunOf18Utc(minutesFrom18 = -5)

    @Test
    fun afterASleepTwoMinutesBeforeARunTheRunIsAskedFor() = sleepAcrossTheRunOf18Utc(minutesFrom18 = -2)

    @Test
    fun afterASleepAtARunTheNextRunIsAskedFor() = sleepAcrossTheRunOf18Utc(minutesFrom18 = 0)

    @Test
    fun afterASleepFiveMinutesAfterARunTheNextRunIsAskedFor() = sleepAcrossTheRunOf18Utc(minutesFrom18 = 5)

    @Test
    fun afterASleepAWaitTheServiceNamedIsOverAndIsTriedAgainWithinAMinute() = runTest {
        failure = RemoteApiException(429, "Too many requests", retryAfterMillis = HOUR_MILLIS)
        var sleptMillis = 0L
        val repository = FoehnRepository(
            store = store,
            fetch = { sector ->
                requests += sector
                failure?.let { throw it }
                series(sector, difference)
            },
            enabled = enabled,
            nowMillis = { DECEMBER_24_10_H + sleptMillis + testScheduler.currentTime },
            timeSource = testTimeSource,
        )
        val states = mutableListOf<FoehnState?>()
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).toList(states) }
        runCurrent()
        assertIs<FoehnState.Unavailable>(states.last())

        failure = null
        sleptMillis = 2 * HOUR_MILLIS
        advanceTimeBy(60_001)
        runCurrent()
        assertEquals(2, requests.size, "the wait ended during the sleep")
        assertIs<FoehnState.Ready>(states.last())
    }

    private fun sleepAcrossTheRunOf18Utc(minutesFrom18: Int) = runTest {
        val startMillis = DECEMBER_24_10_H + 9 * HOUR_MILLIS + minutesFrom18 * 60_000L
        var sleptMillis = 0L
        val repository = FoehnRepository(
            store = store,
            fetch = { sector ->
                requests += sector
                series(sector, difference)
            },
            enabled = enabled,
            nowMillis = { startMillis + sleptMillis + testScheduler.currentTime },
            timeSource = testTimeSource,
        )
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).collect {} }
        runCurrent()
        assertEquals(1, requests.size, "the first answer")

        sleptMillis = 4 * HOUR_MILLIS
        advanceTimeBy(60_001)
        runCurrent()
        assertEquals(2, requests.size, "the run due during the sleep")
    }

    @Test
    fun whileShownAFailureIsTriedAgain() = runTest {
        failure = IOException("offline")
        val states = mutableListOf<FoehnState?>()
        backgroundScope.launch { repository().observe(INNSBRUCK.first, INNSBRUCK.second).toList(states) }
        runCurrent()
        assertIs<FoehnState.Unavailable>(states.last())

        failure = null
        advanceTimeBy(31_000)
        runCurrent()

        assertIs<FoehnState.Ready>(states.last())
        assertEquals(2, requests.size)
    }

    @Test
    fun theUserCanAskAgainAfterAFailureButNotForACurrentAnswer() = runTest {
        failure = IOException("offline")
        val repository = repository()
        val states = mutableListOf<FoehnState?>()
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).toList(states) }
        // After a long outage the next try by itself is 5 minutes away.
        advanceTimeBy(20 * 60_000)
        runCurrent()
        val failed = requests.size

        failure = null
        repository.retryFailed()
        runCurrent()
        assertIs<FoehnState.Ready>(states.last())
        assertEquals(failed + 1, requests.size)

        repository.retryFailed()
        advanceTimeBy(60_000)
        assertEquals(failed + 1, requests.size)
    }

    @Test
    fun askingAgainWhileARequestRunsSendsNoOther() = runTest {
        val repository = repository()
        answerDelayMillis = 5_000
        failure = IOException("offline")
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).collect {} }
        runCurrent()

        repeat(3) { repository.retryFailed() }
        advanceTimeBy(20_000)

        assertEquals(1, requests.size)
    }

    @Test
    fun theUserMayRenewAnAnswerThatCanStillBeShown() = runTest {
        repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled()
        now += 6 * HOUR_MILLIS
        failure = IOException("offline")
        val repository = repository()
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).collect {} }
        runCurrent()

        repository.retryFailed()
        runCurrent()

        assertEquals(listOf(false, true, false), unasked)
    }

    @Test
    fun aReturnOfTheNetworkAsksOnceForWhatFailedWithoutIt() = runTest {
        failure = IOException("offline")
        val repository = repository()
        val states = mutableListOf<FoehnState?>()
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).toList(states) }
        runCurrent()

        failure = null
        repository.retryAfterOffline()
        runCurrent()
        assertIs<FoehnState.Ready>(states.last())
        // Nobody asked for it, though there is nothing to show yet.
        assertEquals(listOf(false, true), unasked)

        repository.retryAfterOffline()
        advanceTimeBy(60_000)
        assertEquals(2, requests.size)
    }

    @Test
    fun aReturnDuringTheRequestRetriesOneOfflineFailureAgainstTheBudget() = runTest {
        failure = IOException("offline")
        answerDelayMillis = 5_000
        val repository = repository()
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).collect {} }
        runCurrent()

        advanceTimeBy(2_000)
        repository.retryAfterOffline()
        advanceTimeBy(10_000)

        assertEquals(listOf(false, true), unasked)
    }

    @Test
    fun aReturnOfTheNetworkLeavesTheBackoffAfterAnAnswerOfTheService() = runTest {
        failure = RemoteApiException(503, "Unavailable")
        val repository = repository()
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).collect {} }
        runCurrent()

        repository.retryAfterOffline()
        runCurrent()
        assertEquals(1, requests.size)
    }

    @Test
    fun aWaitTheServiceNamesIsKept() = runTest {
        failure = RemoteApiException(429, "Too many requests", retryAfterMillis = HOUR_MILLIS)
        val repository = repository()
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).collect {} }
        advanceTimeBy(HOUR_MILLIS - 1)
        runCurrent()
        // Not even the user can ask earlier.
        repository.retryFailed()
        runCurrent()
        assertEquals(1, requests.size)

        advanceTimeBy(2)
        runCurrent()
        assertEquals(2, requests.size)
    }

    @Test
    fun theUserCanAskOnceTheNamedWaitIsOverInTheMiddleOfTheBackoff() = runTest {
        failure = RemoteApiException(503, "Unavailable", retryAfterMillis = 2_000)
        val repository = repository(nowMillis = { DECEMBER_24_10_H + testScheduler.currentTime })
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).collect {} }
        // Failures at 0, 30, 90, 210 and 450 seconds; the next try by itself is 5 minutes away.
        advanceTimeBy(451_000)
        assertEquals(5, requests.size)

        repository.retryFailed()
        advanceTimeBy(9_000)
        assertEquals(5, requests.size, "a tap within the named wait sends nothing, then or later")

        repository.retryFailed()
        advanceTimeBy(60_000)
        assertEquals(6, requests.size)
    }

    @Test
    fun theUserCanAskOnceTheBudgetNoLongerHoldsARefusal() = runTest {
        val clock = { DECEMBER_24_10_H + testScheduler.currentTime }
        val budget = OpenMeteoCallBudget(InMemoryKeyValueStorage(), clock, StandardTestDispatcher(testScheduler))
        var sent = 0
        val repository = FoehnRepository(
            store = store,
            fetch = {
                budget.take(1.0, unasked = false)
                sent++
                // A refusal without a header: the budget keeps a minute of its own.
                budget.onRateLimited(null)
                throw RemoteApiException(429, "Too many requests")
            },
            enabled = enabled,
            nowMillis = clock,
            timeSource = testTimeSource,
        )
        backgroundScope.launch { repository.observe(INNSBRUCK.first, INNSBRUCK.second).collect {} }
        // The try after 30 seconds meets the wait of the budget; the next one by itself comes after 90.
        advanceTimeBy(40_000)
        repository.retryFailed()
        advanceTimeBy(25_000)
        assertEquals(1, sent)

        repository.retryFailed()
        advanceTimeBy(1_000)
        assertEquals(2, sent)
    }

    @Test
    fun oldStoredDataWithoutFoehnStillOpens() = runTest {
        val placeForecast = ForecastCacheRecord(
            placeId = "47.2692,11.4041",
            requestedModelApiName = "icon_seamless",
            resolvedModelApiName = "icon_seamless",
            forecastDays = 7,
            hourlyDataJson = """{"latitude":47.27,"longitude":11.4,"hourlyPoints":[],"dailyForecasts":[]}""",
            fetchedAtMillis = now,
            nextExpectedUpdateMillis = now + 1,
        )
        store.upsert(placeForecast)

        val ready = repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled()

        assertIs<FoehnState.Ready>(ready)
        assertEquals(placeForecast, store.read(placeForecast.placeId, "icon_seamless"))
    }

    @Test
    fun anUnreadableSavedAnswerIsAskedForAgain() = runTest {
        store.upsert(
            ForecastCacheRecord(
                placeId = "foehn:bolzano-innsbruck",
                requestedModelApiName = "icon_seamless",
                resolvedModelApiName = "icon_seamless",
                forecastDays = 5,
                hourlyDataJson = "not json",
                fetchedAtMillis = now,
                nextExpectedUpdateMillis = now + 3_600_000,
            ),
        )

        assertIs<FoehnState.Ready>(repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled())
        assertEquals(listOf(FoehnSector.TYROL), requests)
    }

    @Test
    fun anExpiredAnswerIsAskedForAgain() = runTest {
        val repository = repository()
        repository.observe(INNSBRUCK.first, INNSBRUCK.second).settled()

        now += 2 * HOUR_MILLIS
        repository.observe(INNSBRUCK.first, INNSBRUCK.second).settled()
        assertEquals(1, requests.size, "fetched at 09 UTC, the next icon run is expected after 12 UTC")

        now += HOUR_MILLIS
        repository.observe(INNSBRUCK.first, INNSBRUCK.second).settled()
        assertEquals(2, requests.size)
    }

    @Test
    fun aFailedRefreshShowsTheSavedAnswerAsStale() = runTest {
        val repository = repository()
        repository.observe(INNSBRUCK.first, INNSBRUCK.second).settled()
        now += 4 * HOUR_MILLIS
        failure = IOException("offline")

        val ready = assertIs<FoehnState.Ready>(repository.observe(INNSBRUCK.first, INNSBRUCK.second).settled())

        assertTrue(ready.isStale)
        assertEquals(2, requests.size)
    }

    @Test
    fun aFailureWithoutASavedAnswerIsUnavailable() = runTest {
        failure = IOException("offline")

        val state = repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled()

        assertIs<FoehnState.Unavailable>(state)
    }

    @Test
    fun anAnswerOlderThanThreeDaysIsNotShownAfterAFailure() = runTest {
        repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled()
        now += 6 * DAY_MILLIS
        failure = IOException("offline")

        assertIs<FoehnState.Unavailable>(repository().observe(INNSBRUCK.first, INNSBRUCK.second).settled())
    }

    /** The first state after loading; the flow itself goes on while it is collected. */
    private suspend fun Flow<FoehnState?>.settled(): FoehnState? = first { it !is FoehnState.Loading }

    /** Five local days from the date of [now], every hour with the same [difference] of the pair and [humidity]. */
    private fun series(sector: FoehnSector, difference: Double): FoehnPressureSeries {
        val firstDay = if (now >= DECEMBER_24_10_H) 24 else 15
        val month = if (now >= DECEMBER_24_10_H) "12" else "06"
        val points = sector.points
        val hours = (0 until 5).flatMap { day ->
            (0..23).map { hour ->
                val date = "2026-$month-${firstDay + day}"
                FoehnPressureHour(
                    date = date,
                    hour = hour,
                    pressureHpa = points.mapIndexed { index, _ -> if (index == 0) 1_015.0 + difference else 1_015.0 },
                    humidityPercent = if (sector.needsHumidity) points.map { humidity } else emptyList(),
                )
            }
        }
        return FoehnPressureSeries(
            sectorKey = sector.key,
            points = points.map { it.name },
            withHumidity = sector.needsHumidity,
            withTemperature = sector.needsTemperature,
            hours = hours,
        )
    }

    private companion object {
        const val HOUR_MILLIS = 3_600_000L
        const val DAY_MILLIS = 24 * HOUR_MILLIS

        /** 2026-12-24 09:00 UTC, 10:00 in Central Europe. */
        const val DECEMBER_24_10_H = 1_798_102_800_000L

        /** 2026-06-15 09:00 UTC, 11:00 in Central Europe. */
        const val JUNE_15_11_H = 1_781_514_000_000L

        val BRAUNECK = 47.6656 to 11.5214
        val INNSBRUCK = 47.2692 to 11.4041
        val ALTDORF = 46.8804 to 8.6444
        val LOCARNO = 46.1670 to 8.7943
        val COLOMBIA = 4.4125 to -76.1547
        val MUNICH = 48.1372 to 11.5755
        val BOLZANO = 46.4983 to 11.3548
        val TRENTO = 46.0667 to 11.1167
        val CHAMONIX = 45.9237 to 6.8694
    }
}
