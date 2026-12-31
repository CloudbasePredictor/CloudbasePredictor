package com.cloudbasepredictor.ui.panes

import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import kotlin.test.Test
import kotlin.test.assertEquals

class PanePreferencesTest {
    private val storage = InMemoryKeyValueStorage()
    private val phone = windowLayout(800f, 360f)
    private val tablet = windowLayout(1280f, 800f)
    private val uprightTablet = windowLayout(800f, 1280f)

    @Test
    fun bothPanesAreOpenAtFirstExceptOnAPhone() {
        val preferences = PanePreferences(storage)

        assertEquals(true, preferences.isForecastOpen)
        assertEquals(true, preferences.isMapOpen(tablet))
        assertEquals(true, preferences.isMapOpen(uprightTablet))
        assertEquals(false, preferences.isMapOpen(phone))
        PaneArrangement.entries.forEach { assertEquals(it.defaultShare, preferences.share(it)) }
    }

    @Test
    fun choicesOutliveTheApp() {
        PanePreferences(storage).apply {
            isForecastOpen = false
            setMapOpen(tablet, false)
            setMapOpen(phone, true)
            setShare(PaneArrangement.STACKED, 0.5f)
        }

        val restarted = PanePreferences(storage)
        assertEquals(false, restarted.isForecastOpen)
        assertEquals(false, restarted.isMapOpen(tablet))
        assertEquals(false, restarted.isMapOpen(uprightTablet), "turning a tablet does not open the map")
        assertEquals(true, restarted.isMapOpen(phone))
        assertEquals(0.5f, restarted.share(PaneArrangement.STACKED))
        assertEquals(PaneArrangement.BESIDE.defaultShare, restarted.share(PaneArrangement.BESIDE))
    }

    @Test
    fun theChoicesOfAnEarlierReleaseAreRead() {
        storage.putBoolean("pane_forecast_open", false)
        storage.putBoolean("pane_map_open", false)
        storage.putBoolean("pane_map_open_short", true)
        storage.putFloat("pane_share_beside", 0.4f)
        storage.putFloat("pane_share_stacked", 0.6f)

        val preferences = PanePreferences(storage)
        assertEquals(false, preferences.isForecastOpen)
        assertEquals(false, preferences.isMapOpen(tablet))
        assertEquals(true, preferences.isMapOpen(phone))
        assertEquals(0.4f, preferences.share(PaneArrangement.BESIDE))
        assertEquals(0.6f, preferences.share(PaneArrangement.STACKED))
    }

    @Test
    fun unusableShareIsIgnored() {
        storage.putFloat("pane_share_beside", 7f)

        assertEquals(PaneArrangement.BESIDE.defaultShare, PanePreferences(storage).share(PaneArrangement.BESIDE))
    }

    @Test
    fun closedPaneComesBackBesideTheOther() {
        val preferences = PanePreferences(storage)

        assertEquals(true, preferences.showMap(phone, isForecastShown = true))
        assertEquals(true, preferences.isMapOpen(phone))

        preferences.isForecastOpen = false
        preferences.setMapOpen(phone, false)
        assertEquals(false, preferences.showMap(phone), "a closed forecast stays closed")
        preferences.showForecast(phone, isMapShown = true)
        assertEquals(true, preferences.isForecastOpen)
        assertEquals(true, preferences.isMapOpen(phone))
    }

    @Test
    fun windowForOnePaneLeavesTheChoicesAlone() {
        val single = windowLayout(700f, 500f)
        val preferences = PanePreferences(storage).apply {
            isForecastOpen = false
            setMapOpen(tablet, false)
        }

        assertEquals(false, preferences.showMap(single, isForecastShown = true))
        preferences.showForecast(single, isMapShown = true)
        assertEquals(false, preferences.isForecastOpen)
        assertEquals(false, preferences.isMapOpen(tablet))
    }
}
