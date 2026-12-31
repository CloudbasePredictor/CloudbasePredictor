package com.cloudbasepredictor.data.place

import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.PlaceLocation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RecentPlacesStoreTest {
    private val storage = InMemoryKeyValueStorage()
    private var now = 1_000L
    private val store = RecentPlacesStore(storage) { now }

    @Test
    fun record_putsTheNewestFirstAndKeepsOneEntryPerPlace() {
        store.record(PlaceLocation(47.0, 11.0, "Brauneck"), RecentPlaceKind.LAUNCH_SITE)
        now = 2_000L
        store.record(PlaceLocation(46.0, 10.0), RecentPlaceKind.POINT)
        now = 3_000L
        store.record(PlaceLocation(47.00001, 11.00001, "Brauneck"), RecentPlaceKind.LAUNCH_SITE)

        val places = store.places.value
        assertEquals(listOf("Brauneck", null), places.map { it.name })
        assertEquals(3_000L, places.first().openedAtMillis)
    }

    @Test
    fun record_keepsTheLastTen() {
        repeat(12) { index ->
            now = index.toLong()
            store.record(PlaceLocation(40.0 + index, 10.0), RecentPlaceKind.POINT)
        }

        assertEquals(RecentPlacesStore.MAX_RECENT_PLACES, store.places.value.size)
        assertEquals(51.0, store.places.value.first().latitude)
    }

    @Test
    fun places_surviveARestart() {
        store.record(PlaceLocation(47.0, 11.0, "Brauneck"), RecentPlaceKind.FAVORITE)

        val restarted = RecentPlacesStore(storage) { now }

        assertEquals(store.places.value, restarted.places.value)
    }

    @Test
    fun clear_emptiesTheList() {
        store.record(PlaceLocation(47.0, 11.0), RecentPlaceKind.POINT)

        store.clear()

        assertTrue(store.places.value.isEmpty())
        assertTrue(RecentPlacesStore(storage) { now }.places.value.isEmpty())
    }

    @Test
    fun record_keepsWhatAnotherTabHasStored() {
        val otherTab = RecentPlacesStore(storage) { now }
        otherTab.record(PlaceLocation(47.0, 11.0, "Brauneck"), RecentPlaceKind.FAVORITE)

        store.record(PlaceLocation(46.0, 10.0, "Fiesch"), RecentPlaceKind.LAUNCH_SITE)

        assertEquals(listOf("Fiesch", "Brauneck"), store.places.value.map { it.name })
        assertEquals(store.places.value, RecentPlacesStore(storage) { now }.places.value)

        otherTab.onStorageChanged()
        assertEquals(store.places.value, otherTab.places.value)
    }

    /** As the releases since 1.11.0 write it. An entry that cannot be read would empty the whole list. */
    @Test
    fun theListOfAnEarlierReleaseIsRead() {
        storage.putString(
            "recent_places",
            """[{"name":"Brauneck","latitude":47.6631,"longitude":11.5217,"kind":"LAUNCH_SITE","openedAtMillis":3},""" +
                """{"latitude":46.0,"longitude":10.0,"kind":"POINT","openedAtMillis":2},""" +
                """{"name":"Fiesch","latitude":46.4,"longitude":8.1,"kind":"FAVORITE","openedAtMillis":1}]""",
        )

        val expected = listOf(
            RecentPlace("Brauneck", 47.6631, 11.5217, RecentPlaceKind.LAUNCH_SITE, 3),
            RecentPlace(null, 46.0, 10.0, RecentPlaceKind.POINT, 2),
            RecentPlace("Fiesch", 46.4, 8.1, RecentPlaceKind.FAVORITE, 1),
        )
        assertEquals(expected, RecentPlacesStore(storage) { now }.places.value)
    }

    @Test
    fun brokenStoredText_givesAnEmptyList() {
        storage.putString(RecentPlacesStore.STORAGE_KEY, "{not json")

        assertTrue(RecentPlacesStore(storage) { now }.places.value.isEmpty())
    }
}
