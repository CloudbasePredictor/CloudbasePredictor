package com.cloudbasepredictor.data.place

import android.content.SharedPreferences
import com.cloudbasepredictor.data.forecast.clampTopAltitudeKm
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.preferences.UserPreferencesBackup
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.di.FavoritePlacesBackupPreferences
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.SavedPlace
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

object FavoritePlacesBackupContract {
    const val PREFS_NAME = "favorite_places_backup"
    const val PREFS_FILE_NAME = "$PREFS_NAME.xml"
}

@Suppress("TooManyFunctions")
@SingleIn(AppScope::class)
class FavoritePlacesBackupStore @Inject constructor(
    @param:FavoritePlacesBackupPreferences private val prefs: SharedPreferences,
    private val json: Json,
) : UserPreferencesBackup {
    private val writeLock = Any()

    fun readFavoritePlaces(): List<SavedPlace> = readPayload()?.toFavoritePlaces().orEmpty()

    fun saveFavoritePlaces(places: List<SavedPlace>) {
        updatePayload { it.withPlaces(places) }
    }

    /** Replaces the stored favorites with [transform] applied to them. */
    fun updateFavoritePlaces(transform: (List<SavedPlace>) -> List<SavedPlace>) {
        updatePayload { it.withPlaces(transform(it.toFavoritePlaces())) }
    }

    override fun readUnitPreset(): UnitPreset? {
        val unitPresetName = (readPayload()?.unitPreset as? JsonPrimitive)?.contentOrNull ?: return null
        return runCatching { UnitPreset.valueOf(unitPresetName) }.getOrNull()
    }

    override fun saveUnitPreset(unitPreset: UnitPreset) {
        updatePayload { it.copy(unitPreset = JsonPrimitive(unitPreset.name)) }
    }

    override fun readMapLayer(): MapLayerPreference? {
        val mapLayerName = (readPayload()?.mapLayer as? JsonPrimitive)?.contentOrNull ?: return null
        return runCatching { MapLayerPreference.valueOf(mapLayerName) }.getOrNull()
    }

    override fun saveMapLayer(mapLayer: MapLayerPreference) {
        updatePayload { it.copy(mapLayer = JsonPrimitive(mapLayer.name)) }
    }

    override fun readThemePreference(): ThemePreference? {
        val themeName = (readPayload()?.themePreference as? JsonPrimitive)?.contentOrNull ?: return null
        return runCatching { ThemePreference.valueOf(themeName) }.getOrNull()
            ?.takeUnless { it == ThemePreference.AUTO }
    }

    /**
     * Mirrors the theme into the backup payload. [ThemePreference.AUTO] follows the
     * system, so it is cleared rather than stored: a restore then falls back to AUTO.
     */
    override fun saveThemePreference(themePreference: ThemePreference) {
        val stored = themePreference
            .takeUnless { it == ThemePreference.AUTO }
            ?.let { JsonPrimitive(it.name) }
        updatePayload { it.copy(themePreference = stored) }
    }

    override fun readStartWithFavorites(): Boolean? {
        return (readPayload()?.startWithFavorites as? JsonPrimitive)?.booleanOrNull
    }

    override fun saveStartWithFavorites(startWithFavorites: Boolean) {
        updatePayload { it.copy(startWithFavorites = JsonPrimitive(startWithFavorites)) }
    }

    override fun readForecastModel(): ForecastModel? =
        (readPayload()?.forecastModel as? JsonPrimitive)?.contentOrNull?.let(ForecastModel::fromApiName)

    override fun saveForecastModel(model: ForecastModel) {
        updatePayload { it.copy(forecastModel = JsonPrimitive(model.apiName)) }
    }

    override fun readShowLaunchSites(): Boolean? = readPayload()?.showLaunchSites.asBoolean()

    override fun saveShowLaunchSites(show: Boolean) {
        updatePayload { it.copy(showLaunchSites = JsonPrimitive(show)) }
    }

    override fun readShowFoehn(): Boolean? = readPayload()?.showFoehn.asBoolean()

    override fun saveShowFoehn(show: Boolean) {
        updatePayload { it.copy(showFoehn = JsonPrimitive(show)) }
    }

    override fun readTopAltitudeKm(): Float? = readHeight(KEY_TOP_ALTITUDE)?.let(::clampTopAltitudeKm)

    override fun saveTopAltitudeKm(value: Float) = saveHeight(KEY_TOP_ALTITUDE, value)

    override fun readStuveTopAltitudeKm(): Float? = readHeight(KEY_STUVE_TOP_ALTITUDE)?.let(::clampTopAltitudeKm)

    override fun saveStuveTopAltitudeKm(value: Float) = saveHeight(KEY_STUVE_TOP_ALTITUDE, value)

    private fun JsonElement?.asBoolean(): Boolean? =
        (this as? JsonPrimitive)?.takeUnless { it.isString }?.booleanOrNull

    private fun readHeight(key: String): Float? = try {
        prefs.getFloat(key, Float.NaN).takeIf(Float::isFinite)
    } catch (_: ClassCastException) {
        null
    }

    // Pinch gestures update these keys independently of the favorites and settings payload.
    private fun saveHeight(key: String, value: Float) {
        val height = clampTopAltitudeKm(value) ?: return
        if (height != readHeight(key)) prefs.edit().putFloat(key, height).apply()
    }

    /**
     * Writes replace the whole payload, and callers run on the main and I/O
     * dispatchers; the lock keeps one read-modify-write from dropping another's field.
     * `apply()` updates the in-memory preferences before it returns, so the next writer
     * inside the lock reads the new payload.
     */
    private fun updatePayload(transform: (FavoritePlacesBackupPayload) -> FavoritePlacesBackupPayload) {
        synchronized(writeLock) {
            val current = readPayload() ?: FavoritePlacesBackupPayload()
            val updated = transform(current)
            if (updated != current) savePayload(updated)
        }
    }

    private fun readPayload(): FavoritePlacesBackupPayload? {
        val payload = prefs.getString(KEY_PAYLOAD, null) ?: return null
        return try {
            json.decodeFromString<FavoritePlacesBackupPayload>(payload)
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: SerializationException) {
            null
        }
    }

    private fun savePayload(payload: FavoritePlacesBackupPayload) {
        prefs.edit()
            .putString(KEY_PAYLOAD, json.encodeToString(payload.copy(schemaVersion = BACKUP_SCHEMA_VERSION)))
            .apply()
    }

    private fun FavoritePlacesBackupPayload.toFavoritePlaces(): List<SavedPlace> {
        return (places as? JsonArray).orEmpty()
            .mapNotNull { entry ->
                runCatching {
                    val place = json.decodeFromJsonElement<FavoritePlaceBackupEntry>(entry)
                    SavedPlace.fromCoordinates(
                        latitude = place.latitude,
                        longitude = place.longitude,
                    ).copy(
                        name = place.name,
                        isFavorite = true,
                    )
                }.getOrNull()
            }
            .distinctBy(SavedPlace::id)
    }

    private fun FavoritePlacesBackupPayload.withPlaces(places: List<SavedPlace>): FavoritePlacesBackupPayload {
        val entries = places
            .filter(SavedPlace::isFavorite)
            .distinctBy(SavedPlace::id)
            .map { place ->
                FavoritePlaceBackupEntry(
                    name = place.name,
                    latitude = place.latitude,
                    longitude = place.longitude,
                )
            }
        return copy(places = json.encodeToJsonElement(entries))
    }

    private companion object {
        const val KEY_PAYLOAD = "payload"
        const val KEY_TOP_ALTITUDE = "topAltitudeKm"
        const val KEY_STUVE_TOP_ALTITUDE = "stuveTopAltitudeKm"
    }
}

private const val BACKUP_SCHEMA_VERSION = 5

@Serializable
@OptIn(ExperimentalSerializationApi::class)
private data class FavoritePlacesBackupPayload(
    @EncodeDefault
    val schemaVersion: Int = BACKUP_SCHEMA_VERSION,
    val places: JsonElement = JsonArray(emptyList()),
    val unitPreset: JsonElement? = null,
    val mapLayer: JsonElement? = null,
    val themePreference: JsonElement? = null,
    val startWithFavorites: JsonElement? = null,
    val forecastModel: JsonElement? = null,
    val showLaunchSites: JsonElement? = null,
    val showFoehn: JsonElement? = null,
)

@Serializable
private data class FavoritePlaceBackupEntry(
    val name: String,
    val latitude: Double,
    val longitude: Double,
)
