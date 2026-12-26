package com.cloudbasepredictor.data.datasource

import com.cloudbasepredictor.data.places.DayKind
import com.cloudbasepredictor.data.places.NoFlyingReason
import com.cloudbasepredictor.data.places.summarizeForecast
import com.cloudbasepredictor.model.SavedPlace
import org.junit.Assert.assertEquals
import org.junit.Test

/** The fake forecast gives the list of places a varied week: each kind of day has its own summary. */
class FakeForecastWeekTest {
    @Test
    fun everyKindOfDayHasItsOwnSummary() {
        val place = SavedPlace("place:test", "Test", latitude = 47.0, longitude = 11.0)
        val days = summarizeForecast(fakeForecastData(place, forecastDays = 6, nowMillis = NOW)).days

        val kinds = days.indices.map { fakeDayKind(place, it) }
        assertEquals(FakeDay.entries.toSet(), kinds.toSet())
        days.zip(kinds).forEach { (day, kind) ->
            val expected = when (kind) {
                FakeDay.FAIR -> DayKind.FULL to null
                FakeDay.SHORT -> DayKind.SHORT to null
                FakeDay.RAIN -> DayKind.NONE to NoFlyingReason.RAIN
                FakeDay.WIND -> DayKind.NONE to NoFlyingReason.WIND
                FakeDay.WEAK -> DayKind.NONE to NoFlyingReason.WEAK
            }
            assertEquals("$kind on ${day.date}", expected, day.kind to day.reason)
        }
    }

    @Test
    fun todayIsFairEverywhereAndTheWeekStartsElsewhereForAnotherPlace() {
        val here = SavedPlace("place:a", "A", latitude = 47.0, longitude = 11.0)
        val there = SavedPlace("place:b", "B", latitude = 47.1, longitude = 11.0)

        assertEquals(FakeDay.FAIR, fakeDayKind(here, 0))
        assertEquals(FakeDay.FAIR, fakeDayKind(there, 0))
        assertEquals(fakeDayKind(here, 2), fakeDayKind(there, 1))
    }

    private companion object {
        /** 2026-07-01 08:00 UTC. */
        const val NOW = 1_782_892_800_000L
    }
}
