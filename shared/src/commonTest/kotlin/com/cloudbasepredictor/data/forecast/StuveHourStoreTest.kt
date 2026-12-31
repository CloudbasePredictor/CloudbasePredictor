package com.cloudbasepredictor.data.forecast

import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.PlaceLocation
import kotlin.test.Test
import kotlin.test.assertEquals

class StuveHourStoreTest {
    private val storage = InMemoryKeyValueStorage()
    private val store = StuveHourStore(storage)
    private val brauneck = PlaceLocation(47.6631, 11.5217, "Brauneck")
    private val pilatus = PlaceLocation(46.9792, 8.2555, "Pilatus")

    @Test
    fun chosenHour_isKeptForItsPlaceOnlyAndSurvivesARestart() {
        store.choose(brauneck, 15)

        val restarted = StuveHourStore(storage)
        assertEquals(15, restarted.hourFor(brauneck))
        assertEquals(12, restarted.hourFor(pilatus))
    }

    @Test
    fun linkedHour_winsAndIsNotStored() {
        store.choose(brauneck, 15)

        assertEquals(9, store.hourFor(brauneck, linkedHour = 9))
        assertEquals(12, store.hourFor(brauneck, linkedHour = 12))
        assertEquals(15, store.hourFor(brauneck))
    }

    @Test
    fun pointsWithinReach_shareOneHour() {
        val launchSite = PlaceLocation(47.6640, 11.5217, "Launch site 100 m north")
        store.choose(brauneck, 15)
        assertEquals(15, store.hourFor(launchSite))

        store.choose(launchSite, 17)

        assertEquals(17, store.hourFor(brauneck))
        assertEquals(12, store.hourFor(PlaceLocation(47.6680, 11.5217)))
    }

    @Test
    fun betweenTwoPlaces_theNearestOneGivesTheHour() {
        store.choose(PlaceLocation(47.0000, 11.0), 10)
        store.choose(PlaceLocation(47.0027, 11.0), 16)

        assertEquals(10, store.hourFor(PlaceLocation(47.0012, 11.0)))
        assertEquals(16, store.hourFor(PlaceLocation(47.0015, 11.0)))
    }

    @Test
    fun onlyTheLastPlacesWithAChosenHourStay() {
        val places = List(StuveHourStore.MAX_PLACES + 1) { PlaceLocation(40.0 + it, 10.0) }
        places.dropLast(1).forEach { store.choose(it, 15) }
        store.choose(places.first(), 16)

        store.choose(places.last(), 17)

        assertEquals(16, store.hourFor(places.first()))
        assertEquals(12, store.hourFor(places[1]))
        assertEquals(15, store.hourFor(places[2]))
        assertEquals(17, store.hourFor(places.last()))
    }

    @Test
    fun theHoursOfAnEarlierReleaseAreRead() {
        storage.putString("stuve_hours", """[{"latitude":47.6631,"longitude":11.5217,"hour":16}]""")

        assertEquals(16, store.hourFor(brauneck))
    }

    @Test
    fun unreadableStoredHours_giveNoonAndAreReplaced() {
        storage.putString(StuveHourStore.STORAGE_KEY, "{not json")
        assertEquals(12, store.hourFor(brauneck))

        storage.putString(StuveHourStore.STORAGE_KEY, """[{"latitude":47.6631,"longitude":11.5217,"hour":3}]""")
        assertEquals(12, store.hourFor(brauneck))

        store.choose(brauneck, 15)
        assertEquals(15, store.hourFor(brauneck))
    }
}
