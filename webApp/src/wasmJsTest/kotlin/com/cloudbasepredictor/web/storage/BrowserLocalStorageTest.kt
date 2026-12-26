@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
@file:Suppress("MagicNumber")

package com.cloudbasepredictor.web.storage

import com.cloudbasepredictor.model.SavedPlace
import kotlinx.browser.window
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.w3c.dom.Storage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowserLocalStorageTest {
    @Test
    fun keyValueStateRoundTripsAndTypedWritesReplaceTheOldType() {
        val storageKey = uniqueBrowserKey("user-state")
        val legacyKey = uniqueBrowserKey("legacy-settings")
        window.localStorage.removeItem(storageKey)
        try {
            val first = BrowserLocalStorageKeyValueStorage(storageKey, legacyKey)
            first.putString("theme_preference", "DARK")
            first.putBoolean("start_with_favorites", false)
            first.putFloat("visible_top_altitude_km", 4.5f)
            first.putString("start_with_favorites", "retyped")

            val reloaded = BrowserLocalStorageKeyValueStorage(storageKey, legacyKey)
            assertEquals("DARK", reloaded.getString("theme_preference"))
            assertEquals("retyped", reloaded.getString("start_with_favorites"))
            assertNull(reloaded.getBoolean("start_with_favorites"))
            assertEquals(4.5f, reloaded.getFloat("visible_top_altitude_km"))

            val root = Json.parseToJsonElement(window.localStorage.getItem(storageKey)!!).jsonObject
            assertEquals(1, root.getValue("schemaVersion").jsonPrimitive.content.toInt())
            assertTrue("start_with_favorites" in root.getValue("strings").jsonObject)
            assertFalse("start_with_favorites" in root.getValue("booleans").jsonObject)
        } finally {
            window.localStorage.removeItem(storageKey)
            window.localStorage.removeItem(legacyKey)
        }
    }

    @Test
    fun userStateOfANewerVersionStaysUntouchedWhileWritesFallBackToMemory() {
        val original = """{"schemaVersion":99,"strings":{"future":"value"},"booleans":{},"floats":{}}"""
        val storage = fakeStorage(isFull = false)
        storage.setItem("state", original)
        val state = BrowserLocalStorageKeyValueStorage("state", storage = storage)
        state.putString("session", "value")

        assertEquals("value", state.getString("session"))
        assertEquals(original, storage.getItem("state"))
        assertNull(BrowserLocalStorageKeyValueStorage("state", storage = storage).getString("session"))
    }

    @Test
    fun unreadableUserStateKeepsItsGoodValuesAndDoesNotStopSaving() {
        listOf(
            "not-json" to null,
            """{"schemaVersion":1,"strings":{"theme":"DARK","bad":[]},"booleans":7}""" to "DARK",
        ).forEach { (original, theme) ->
            val storage = fakeStorage(isFull = false)
            storage.setItem("state", original)
            BrowserLocalStorageKeyValueStorage("state", storage = storage).putString("unit", "METRIC")

            val reloaded = BrowserLocalStorageKeyValueStorage("state", storage = storage)
            assertEquals(theme to "METRIC", reloaded.getString("theme") to reloaded.getString("unit"))
            assertEquals(original, storage.getItem("state.unreadable"))
        }
    }

    @Test
    fun frozenTypeScriptSettingsMigrateOnceAndSystemThemeBecomesAuto() {
        val storageKey = uniqueBrowserKey("migrated-user-state")
        val legacyKey = uniqueBrowserKey("legacy-settings")
        window.localStorage.setItem(
            legacyKey,
            """{"schemaVersion":1,"settings":{"unitPreset":"AVIATION","themeMode":"system"}}""",
        )
        try {
            val storage = BrowserLocalStorageKeyValueStorage(storageKey, legacyKey)

            assertEquals("AVIATION", storage.getString("unit_preset"))
            assertEquals("AUTO", storage.getString("theme_preference"))
            assertNull(window.localStorage.getItem(legacyKey))

            window.localStorage.setItem(
                legacyKey,
                """{"schemaVersion":1,"settings":{"unitPreset":"IMPERIAL","themeMode":"dark"}}""",
            )
            val reloaded = BrowserLocalStorageKeyValueStorage(storageKey, legacyKey)
            assertEquals("AVIATION", reloaded.getString("unit_preset"))
            assertEquals("AUTO", reloaded.getString("theme_preference"))
            assertNull(window.localStorage.getItem(legacyKey))
        } finally {
            window.localStorage.removeItem(storageKey)
            window.localStorage.removeItem(legacyKey)
        }
    }

    @Test
    fun favoritesRoundTripAndFrozenTypeScriptFavoritesMigrateWithValidation() = runTest {
        val storageKey = uniqueBrowserKey("favorites")
        val legacyKey = uniqueBrowserKey("legacy-favorites")
        window.localStorage.setItem(
            legacyKey,
            """{
                "schemaVersion":1,
                "places":[
                    {"name":"  Brauneck  ","latitude":47.6632,"longitude":11.5564},
                    {"name":"duplicate","latitude":47.6632,"longitude":11.5564},
                    {"name":"invalid","latitude":91.0,"longitude":11.0}
                ]
            }""".trimIndent(),
        )
        try {
            val migrated = BrowserLocalStorageFavoritePlaceStore(storageKey, legacyKey)
            val places = migrated.readAll()

            assertEquals(1, places.size)
            assertEquals("Brauneck", places.single().name)
            assertTrue(places.single().isFavorite)
            assertNull(window.localStorage.getItem(legacyKey))

            val additional = SavedPlace.fromCoordinates(46.0, 10.0).copy(name = "Second")
            migrated.upsert(additional)
            val reloaded = BrowserLocalStorageFavoritePlaceStore(storageKey, legacyKey)
            assertEquals(listOf("Second", "Brauneck"), reloaded.readAll().map(SavedPlace::name))

            reloaded.upsert(places.single().copy(name = "Start"))
            val renamed = BrowserLocalStorageFavoritePlaceStore(storageKey, legacyKey).readAll()
            assertEquals(listOf("Second", "Start"), renamed.map(SavedPlace::name))

            reloaded.delete(additional.id)
            val afterDelete = BrowserLocalStorageFavoritePlaceStore(storageKey, legacyKey).readAll()
            assertEquals(listOf("Start"), afterDelete.map(SavedPlace::name))
        } finally {
            window.localStorage.removeItem(storageKey)
            window.localStorage.removeItem(legacyKey)
        }
    }

    @Test
    fun favoriteThatTheBrowserDoesNotStoreIsNotDurable() = runTest {
        val place = SavedPlace.fromCoordinates(46.0, 10.0).copy(name = "Start")
        val working = BrowserLocalStorageFavoritePlaceStore(storage = fakeStorage(isFull = false))
        working.upsert(place)
        assertTrue(working.isDurable)

        val full = BrowserLocalStorageFavoritePlaceStore(storage = fakeStorage(isFull = true))
        assertTrue(full.isDurable)
        full.upsert(place)
        assertFalse(full.isDurable)
        assertEquals(listOf("Start"), full.readAll().map(SavedPlace::name))
    }

    @Test
    fun unreadableFavoriteIsSkippedAndSavingGoesOn() = runTest {
        listOf(
            "not-json" to emptyList(),
            """{"schemaVersion":1,"places":[
                {"id":"a","name":"Good","latitude":46.0,"longitude":10.0,"isFavorite":true},
                {"id":"b","name":{},"latitude":"north"},
                7
            ]}""" to listOf("Good"),
        ).forEach { (original, names) ->
            val storage = fakeStorage(isFull = false)
            storage.setItem("favorites", original)
            val store = BrowserLocalStorageFavoritePlaceStore("favorites", storage = storage)
            assertEquals(names, store.readAll().map(SavedPlace::name))

            store.upsert(second)
            assertTrue(store.isDurable)
            val reloaded = BrowserLocalStorageFavoritePlaceStore("favorites", storage = storage)
            assertEquals(listOf("Second") + names, reloaded.readAll().map(SavedPlace::name))
            assertEquals(original, storage.getItem("favorites.unreadable"))
        }
    }

    @Test
    fun missingFavoritesAreToldOnceForEachDamagedDocument() = runTest {
        val storage = fakeStorage(isFull = false)
        var toldCount = 0
        fun open() = BrowserLocalStorageFavoritePlaceStore("favorites", storage = storage) { toldCount++ }
        storage.setItem("favorites", "not-json")
        val store = open()
        assertEquals(1, toldCount)
        open()
        assertEquals(1, toldCount, "after a reload")

        storage.setItem("favorites", """{"schemaVersion":1,"places":[7]}""")
        store.onStorageChanged("favorites")
        store.upsert(second)
        assertEquals(2, toldCount, "another damaged document")

        val good = storage.getItem("favorites")!!
        storage.setItem("favorites", good.replace("\"schemaVersion\":1,", ""))
        assertEquals(listOf("Second"), open().readAll().map(SavedPlace::name))
        storage.setItem("favorites", """{"schemaVersion":2,"places":[7]}""")
        open()
        assertEquals(2, toldCount, "nothing is missing or it is a newer version")
    }

    @Test
    fun favoritesOfANewerVersionAreShownButNotOverwritten() = runTest {
        val original = """{"schemaVersion":2,"places":[{"id":"a","name":"Newer","latitude":46.0,"longitude":10.0}]}"""
        val storage = fakeStorage(isFull = false)
        storage.setItem("favorites", original)
        val store = BrowserLocalStorageFavoritePlaceStore("favorites", storage = storage)

        store.upsert(second)

        assertFalse(store.isDurable)
        assertEquals(listOf("Second", "Newer"), store.readAll().map(SavedPlace::name))
        assertEquals(original, storage.getItem("favorites"))
    }

    @Test
    fun twoTabsKeepEachOthersFavorites() = runTest {
        val storage = fakeStorage(isFull = false)
        val (tab, otherTab) = List(2) { BrowserLocalStorageFavoritePlaceStore("favorites", storage = storage) }
        val first = SavedPlace.fromCoordinates(46.0, 10.0).copy(name = "First")
        tab.upsert(first)
        otherTab.upsert(second)
        assertEquals(listOf("Second", "First"), otherTab.readAll().map(SavedPlace::name))

        tab.onStorageChanged("another key")
        assertEquals(listOf("First"), tab.readAll().map(SavedPlace::name))
        tab.onStorageChanged("favorites")
        assertEquals(listOf("Second", "First"), tab.readAll().map(SavedPlace::name))

        otherTab.delete(first.id)
        tab.upsert(second.copy(name = "Renamed"))
        assertEquals(listOf("Renamed"), tab.readAll().map(SavedPlace::name))
    }

    @Test
    fun placesOfALinkComeFirstInTheOrderOfTheLinkAndSavedOnesStay() = runTest {
        val storage = fakeStorage(isFull = false)
        val store = BrowserLocalStorageFavoritePlaceStore("favorites", storage = storage)
        store.upsert(second)
        val pilatus = SavedPlace.fromCoordinates(46.9792, 8.2555).copy(name = "Pilatus Kulm")
        val rigi = SavedPlace.fromCoordinates(47.0549, 8.4862).copy(name = "Rigi Kulm")

        store.addAll(listOf(pilatus, second.copy(name = "Not renamed"), rigi, pilatus))

        val expected = listOf("Pilatus Kulm", "Rigi Kulm", "Second")
        assertEquals(expected, store.readAll().map(SavedPlace::name))
        val reloaded = BrowserLocalStorageFavoritePlaceStore("favorites", storage = storage)
        assertEquals(expected, reloaded.readAll().map(SavedPlace::name))
        assertTrue(reloaded.readAll().all(SavedPlace::isFavorite))
    }
}

internal val second = SavedPlace.fromCoordinates(47.0, 11.0).copy(name = "Second")

@Suppress("UnusedParameter")
internal fun fakeStorage(isFull: Boolean, legacy: String? = null, canRemove: Boolean = true): Storage = js(
    """({
        items: new Map(legacy === null ? [] : [["legacy", legacy]]),
        getItem(key) { return this.items.get(key) ?? null; },
        setItem(key, value) {
            if (isFull) throw new DOMException("Full", "QuotaExceededError");
            this.items.set(key, value);
        },
        removeItem(key) {
            if (!canRemove) throw new DOMException("Blocked", "SecurityError");
            this.items.delete(key);
        },
    })""",
)

private var browserKeyCounter = 0

private fun uniqueBrowserKey(label: String): String {
    browserKeyCounter += 1
    return "cbp.test.$label.$browserKeyCounter"
}
