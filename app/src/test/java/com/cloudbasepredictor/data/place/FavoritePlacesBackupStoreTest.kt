package com.cloudbasepredictor.data.place

import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.WindSpeedUnit
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.testing.FakeSharedPreferences
import com.cloudbasepredictor.testing.userPreferences
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class FavoritePlacesBackupStoreTest {

    private val prefs = FakeSharedPreferences()
    private val store = FavoritePlacesBackupStore(
        prefs = prefs,
        json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        },
    )

    @Test
    fun saveFavoritePlaces_writesOnlyBackupFields() {
        store.saveFavoritePlaces(
            listOf(
                SavedPlace(
                    id = "custom-id",
                    name = "Interlaken",
                    latitude = 46.6863,
                    longitude = 7.8632,
                    isFavorite = true,
                ),
            ),
        )

        val payload = prefs.getString("payload", null).orEmpty()
        assertTrue(payload.contains("\"schemaVersion\":4"))
        assertTrue(payload.contains("\"name\":\"Interlaken\""))
        assertTrue(payload.contains("\"latitude\":46.6863"))
        assertTrue(payload.contains("\"longitude\":7.8632"))
        assertFalse(payload.contains("custom-id"))
        assertFalse(payload.contains("isFavorite"))
    }

    @Test
    fun readFavoritePlaces_rebuildsPlacesFromCoordinates() {
        prefs.edit()
            .putString(
                "payload",
                """
                    {
                      "schemaVersion": 1,
                      "places": [
                        {
                          "name": "Interlaken",
                          "latitude": 46.68634,
                          "longitude": 7.86321
                        }
                      ]
                    }
                """.trimIndent(),
            )
            .apply()

        val places = store.readFavoritePlaces()

        assertEquals(1, places.size)
        assertEquals("place:46.6863:7.8632", places.single().id)
        assertEquals("Interlaken", places.single().name)
        assertEquals(46.68634, places.single().latitude, 0.0)
        assertEquals(7.86321, places.single().longitude, 0.0)
        assertTrue(places.single().isFavorite)
    }

    @Test
    fun readUnitPreset_returnsSavedUnitPreset() {
        prefs.edit()
            .putString(
                "payload",
                """
                    {
                      "schemaVersion": 2,
                      "places": [],
                      "unitPreset": "IMPERIAL"
                    }
                """.trimIndent(),
            )
            .apply()

        assertEquals(UnitPreset.IMPERIAL, store.readUnitPreset())
    }

    @Test
    fun readUnitPreset_missingOrUnknownValue_returnsNullWithoutBreakingFavorites() {
        prefs.edit()
            .putString(
                "payload",
                """
                    {
                      "schemaVersion": 2,
                      "places": [
                        {
                          "name": "Interlaken",
                          "latitude": 46.68634,
                          "longitude": 7.86321
                        }
                      ],
                      "unitPreset": "POTATOES_PER_MINUTE"
                    }
                """.trimIndent(),
            )
            .apply()

        assertEquals(null, store.readUnitPreset())
        assertEquals("Interlaken", store.readFavoritePlaces().single().name)
    }

    @Test
    fun readUnitPreset_malformedValue_returnsNullWithoutBreakingFavorites() {
        prefs.edit()
            .putString(
                "payload",
                """
                    {
                      "schemaVersion": 2,
                      "places": [
                        {
                          "name": "Interlaken",
                          "latitude": 46.68634,
                          "longitude": 7.86321
                        }
                      ],
                      "unitPreset": { "value": "IMPERIAL" }
                    }
                """.trimIndent(),
            )
            .apply()

        assertEquals(null, store.readUnitPreset())
        assertEquals("Interlaken", store.readFavoritePlaces().single().name)
    }

    @Test
    fun readMapLayer_returnsSavedMapLayer() {
        prefs.edit()
            .putString(
                "payload",
                """
                    {
                      "schemaVersion": 3,
                      "places": [],
                      "mapLayer": "ESRI_WORLD_IMAGERY"
                    }
                """.trimIndent(),
            )
            .apply()

        assertEquals(MapLayerPreference.ESRI_WORLD_IMAGERY, store.readMapLayer())
    }

    @Test
    fun readMapLayer_returnsSavedOpenTopoMapLayer() {
        prefs.edit()
            .putString(
                "payload",
                """
                    {
                      "schemaVersion": 3,
                      "places": [],
                      "mapLayer": "OPENTOPOMAP"
                    }
                """.trimIndent(),
            )
            .apply()

        assertEquals(MapLayerPreference.OPENTOPOMAP, store.readMapLayer())
    }

    @Test
    fun readMapLayer_missingOrUnknownValue_returnsNullWithoutBreakingFavorites() {
        prefs.edit()
            .putString(
                "payload",
                """
                    {
                      "schemaVersion": 3,
                      "places": [
                        {
                          "name": "Interlaken",
                          "latitude": 46.68634,
                          "longitude": 7.86321
                        }
                      ],
                      "mapLayer": "UNKNOWN_LAYER"
                    }
                """.trimIndent(),
            )
            .apply()

        assertEquals(null, store.readMapLayer())
        assertEquals("Interlaken", store.readFavoritePlaces().single().name)
    }

    @Test
    fun saveFavoritePlaces_preservesExistingUnitPreset() {
        store.saveUnitPreset(UnitPreset.AVIATION)

        store.saveFavoritePlaces(
            listOf(
                SavedPlace(
                    id = "custom-id",
                    name = "Interlaken",
                    latitude = 46.6863,
                    longitude = 7.8632,
                    isFavorite = true,
                ),
            ),
        )

        assertEquals(UnitPreset.AVIATION, store.readUnitPreset())
        assertTrue(prefs.getString("payload", null).orEmpty().contains("\"unitPreset\":\"AVIATION\""))
    }

    @Test
    fun saveFavoritePlaces_preservesExistingMapLayer() {
        store.saveMapLayer(MapLayerPreference.NASA_GIBS)

        store.saveFavoritePlaces(
            listOf(
                SavedPlace(
                    id = "custom-id",
                    name = "Interlaken",
                    latitude = 46.6863,
                    longitude = 7.8632,
                    isFavorite = true,
                ),
            ),
        )

        assertEquals(MapLayerPreference.NASA_GIBS, store.readMapLayer())
        assertTrue(prefs.getString("payload", null).orEmpty().contains("\"mapLayer\":\"NASA_GIBS\""))
    }

    @Test
    fun saveUnitPreset_preservesExistingFavoritePlaces() {
        store.saveFavoritePlaces(
            listOf(
                SavedPlace(
                    id = "custom-id",
                    name = "Interlaken",
                    latitude = 46.6863,
                    longitude = 7.8632,
                    isFavorite = true,
                ),
            ),
        )

        store.saveUnitPreset(UnitPreset.METRIC_MPS)

        assertEquals(UnitPreset.METRIC_MPS, store.readUnitPreset())
        assertEquals("Interlaken", store.readFavoritePlaces().single().name)
    }

    @Test
    fun saveUnitPreset_preservesExistingMapLayer() {
        store.saveMapLayer(MapLayerPreference.NASA_GIBS)

        store.saveUnitPreset(UnitPreset.METRIC_MPS)

        assertEquals(UnitPreset.METRIC_MPS, store.readUnitPreset())
        assertEquals(MapLayerPreference.NASA_GIBS, store.readMapLayer())
    }

    @Test
    fun saveMapLayer_preservesExistingFavoritePlacesAndUnitPreset() {
        store.saveFavoritePlaces(
            listOf(
                SavedPlace(
                    id = "custom-id",
                    name = "Interlaken",
                    latitude = 46.6863,
                    longitude = 7.8632,
                    isFavorite = true,
                ),
            ),
        )
        store.saveUnitPreset(UnitPreset.AVIATION)

        store.saveMapLayer(MapLayerPreference.NASA_GIBS)

        assertEquals(MapLayerPreference.NASA_GIBS, store.readMapLayer())
        assertEquals(UnitPreset.AVIATION, store.readUnitPreset())
        assertEquals("Interlaken", store.readFavoritePlaces().single().name)
    }

    @Test
    fun backupPreferencesFileName_isStableForRestoringExistingBackups() {
        // Do not change this file name: Google Auto Backup restores data by file path,
        // so renaming it would strand favorites saved by older app versions.
        assertEquals("favorite_places_backup.xml", FavoritePlacesBackupContract.PREFS_FILE_NAME)
        assertEquals("favorite_places_backup", FavoritePlacesBackupContract.PREFS_NAME)

        val onlyThisFile = listOf("sharedpref/favorite_places_backup.xml")
        assertEquals(onlyThisFile, includedFiles("xml/backup_rules.xml", "full-backup-content"))
        assertEquals(onlyThisFile, includedFiles("xml-v28/backup_rules.xml", "full-backup-content"))
        assertEquals(onlyThisFile, includedFiles("xml/data_extraction_rules.xml", "cloud-backup"))
        assertEquals(onlyThisFile, includedFiles("xml/data_extraction_rules.xml", "device-transfer"))
        val android11 = ruleSection("xml-v28/backup_rules.xml", "include")
        assertEquals("clientSideEncryption", android11.getAttribute("requireFlags"))
        val cloud = ruleSection("xml/data_extraction_rules.xml", "cloud-backup")
        assertEquals("true", cloud.getAttribute("disableIfNoEncryptionCapabilities"))
    }

    @Test
    fun saveThemePreference_storesExplicitOverride() {
        store.saveThemePreference(ThemePreference.DARK)

        assertEquals(ThemePreference.DARK, store.readThemePreference())
        assertTrue(prefs.getString("payload", null).orEmpty().contains("\"themePreference\":\"DARK\""))
    }

    @Test
    fun saveThemePreference_auto_isNotBackedUp() {
        store.saveThemePreference(ThemePreference.LIGHT)
        store.saveThemePreference(ThemePreference.AUTO)

        assertEquals(null, store.readThemePreference())
        assertFalse(prefs.getString("payload", null).orEmpty().contains("themePreference"))
    }

    @Test
    fun saveStartWithFavorites_roundTrips() {
        store.saveStartWithFavorites(false)

        assertEquals(false, store.readStartWithFavorites())
        assertTrue(prefs.getString("payload", null).orEmpty().contains("\"startWithFavorites\":false"))
    }

    @Test
    fun saveFavoritePlaces_preservesThemeAndStartWithFavorites() {
        store.saveThemePreference(ThemePreference.DARK)
        store.saveStartWithFavorites(false)

        store.saveFavoritePlaces(
            listOf(
                SavedPlace(
                    id = "custom-id",
                    name = "Interlaken",
                    latitude = 46.6863,
                    longitude = 7.8632,
                    isFavorite = true,
                ),
            ),
        )

        assertEquals(ThemePreference.DARK, store.readThemePreference())
        assertEquals(false, store.readStartWithFavorites())
        assertEquals("Interlaken", store.readFavoritePlaces().single().name)
    }

    /** Versions 1 to 3 of the backup came before the units, the map layer and the start with the favorites. */
    @Test
    fun backupOfAnEarlierVersion_keepsTheDefaultsOfTheSettingsItLacks() {
        (1..3).forEach { version ->
            prefs.edit().putString("payload", """{ "schemaVersion": $version, "places": [] }""").apply()

            assertEquals(null, store.readUnitPreset())
            assertEquals(null, store.readThemePreference())
            assertEquals(null, store.readMapLayer())
            assertEquals(null, store.readStartWithFavorites())
            with(userPreferences(FakeSharedPreferences(), store)) {
                assertEquals(UnitPreset.METRIC_KMH, unitPreset.value)
                assertEquals(WindSpeedUnit.KMH, displayUnits.value.windSpeed)
                assertEquals(ThemePreference.AUTO, themePreference.value)
                assertEquals(MapLayerPreference.OPENFREEMAP, mapLayer.value)
                assertEquals(true, startWithFavorites.value)
            }
        }
    }

    @Test
    fun readFavoritePlaces_ignoresInvalidPayload() {
        prefs.edit().putString("payload", "not-json").apply()

        assertEquals(emptyList<SavedPlace>(), store.readFavoritePlaces())
        assertEquals(null, store.readUnitPreset())
        assertEquals(null, store.readMapLayer())
    }

    private fun ruleSection(path: String, section: String): Element {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$path"))
        return document.getElementsByTagName(section).item(0) as Element
    }

    private fun includedFiles(path: String, section: String): List<String> {
        val includes = ruleSection(path, section).getElementsByTagName("include")
        return List(includes.length) { index ->
            (includes.item(index) as Element).run { "${getAttribute("domain")}/${getAttribute("path")}" }
        }
    }
}
