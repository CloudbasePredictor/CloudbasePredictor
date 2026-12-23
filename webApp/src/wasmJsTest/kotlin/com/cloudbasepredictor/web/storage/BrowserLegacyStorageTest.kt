@file:Suppress("MagicNumber")

package com.cloudbasepredictor.web.storage

import com.cloudbasepredictor.model.SavedPlace
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Documents of the earlier web app beside damaged ones of this app. */
class BrowserLegacyStorageTest {
    @Test
    fun damagedFavoritesAreCompletedFromTheLegacyOnes() = runTest {
        val legacy = """{"schemaVersion":1,"places":[
            {"name":"Old name","latitude":47.0,"longitude":11.0},{"name":"Legacy","latitude":45.0,"longitude":9.0}
        ]}"""
        val saved = fakeStorage(isFull = false)
        BrowserLocalStorageFavoritePlaceStore("favorites", storage = saved).upsert(second)
        val partly = saved.getItem("favorites")!!.replace("}]", "},7]")
        listOf(
            "not-json" to listOf("Old name", "Legacy"),
            partly to listOf("Second", "Legacy"),
        ).forEach { (raw, names) ->
            val storage = fakeStorage(isFull = false)
            storage.setItem("favorites", raw)
            storage.setItem("legacy", legacy)
            repeat(2) {
                val store = BrowserLocalStorageFavoritePlaceStore("favorites", "legacy", storage)
                assertEquals(names, store.readAll().map(SavedPlace::name))
                assertNull(storage.getItem("legacy"))
            }
        }
    }

    @Test
    fun legacyDocumentsThatAreNotMigratedStay() = runTest {
        val storage = fakeStorage(isFull = false)
        listOf("favorites", "state").forEach { storage.setItem(it, "not-json") }
        storage.setItem("legacy", "not-json either")
        BrowserLocalStorageFavoritePlaceStore("favorites", "legacy", storage).upsert(second)
        BrowserLocalStorageFavoritePlaceStore("favorites", "legacy", storage)
        BrowserLocalStorageKeyValueStorage("state", "legacy", storage).putString("unit", "METRIC")
        BrowserLocalStorageKeyValueStorage("state", "legacy", storage)
        assertEquals("not-json either", storage.getItem("legacy"))
    }

    @Test
    fun damagedUserStateIsCompletedFromTheLegacySettings() {
        val storage = fakeStorage(isFull = false)
        storage.setItem("state", """{"schemaVersion":1,"strings":{"theme_preference":"LIGHT"}}""")
        storage.setItem("legacy", """{"schemaVersion":1,"settings":{"unitPreset":"AVIATION","themeMode":"dark"}}""")
        repeat(2) {
            val state = BrowserLocalStorageKeyValueStorage("state", "legacy", storage)
            assertEquals("AVIATION" to "LIGHT", state.getString("unit_preset") to state.getString("theme_preference"))
            assertNull(storage.getItem("legacy"))
        }
    }

    @Test
    fun legacyFavoritesStayWhenTheStorageIsFull() = runTest {
        val storage = fakeStorage(isFull = true, legacy = LEGACY_FAVORITES)
        val store = BrowserLocalStorageFavoritePlaceStore("favorites", "legacy", storage)
        assertEquals(listOf("Legacy"), store.readAll().map(SavedPlace::name))
        assertEquals(LEGACY_FAVORITES, storage.getItem("legacy"))
    }

    @Test
    fun legacySettingsStayWhenTheStorageIsFull() {
        val legacy = """{"schemaVersion":1,"settings":{"unitPreset":"AVIATION","themeMode":"dark"}}"""
        val storage = fakeStorage(isFull = true, legacy = legacy)
        val state = BrowserLocalStorageKeyValueStorage("state", "legacy", storage)
        assertEquals("AVIATION", state.getString("unit_preset"))
        assertEquals(legacy, storage.getItem("legacy"))
    }

    @Test
    fun savingGoesOnWhenTheLegacyFavoritesCannotBeRemoved() = runTest {
        val storage = fakeStorage(isFull = false, legacy = LEGACY_FAVORITES, canRemove = false)
        val store = BrowserLocalStorageFavoritePlaceStore("favorites", "legacy", storage)
        store.upsert(second)
        assertTrue(store.isDurable)
        val reloaded = BrowserLocalStorageFavoritePlaceStore("favorites", "legacy", storage)
        assertEquals(listOf("Second", "Legacy"), reloaded.readAll().map(SavedPlace::name))
    }
}

private const val LEGACY_FAVORITES =
    """{"schemaVersion":1,"places":[{"name":"Legacy","latitude":45.0,"longitude":9.0}]}"""
