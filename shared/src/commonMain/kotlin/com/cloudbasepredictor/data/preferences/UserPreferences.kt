package com.cloudbasepredictor.data.preferences

import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.ForecastModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A second copy of some settings that outlives the [KeyValueStorage], such as the Android backup of
 * the favorites. A setting missing from the storage, or no longer readable there, is taken from it.
 */
@Suppress("TooManyFunctions")
interface UserPreferencesBackup {
    fun readUnitPreset(): UnitPreset?
    fun saveUnitPreset(unitPreset: UnitPreset)
    fun readThemePreference(): ThemePreference?
    fun saveThemePreference(themePreference: ThemePreference)
    fun readMapLayer(): MapLayerPreference?
    fun saveMapLayer(mapLayer: MapLayerPreference)
    fun readStartWithFavorites(): Boolean?
    fun saveStartWithFavorites(startWithFavorites: Boolean)
    fun readForecastModel(): ForecastModel?
    fun saveForecastModel(model: ForecastModel)
    fun readShowLaunchSites(): Boolean?
    fun saveShowLaunchSites(show: Boolean)
    fun readShowFoehn(): Boolean?
    fun saveShowFoehn(show: Boolean)
    fun readTopAltitudeKm(): Float?
    fun saveTopAltitudeKm(value: Float)
    fun readStuveTopAltitudeKm(): Float?
    fun saveStuveTopAltitudeKm(value: Float)
}

/** Reconciles an explicit local choice with its backup before applying any default. */
internal inline fun <T : Any> UserPreferencesBackup?.restoreOrBackUp(
    stored: T?,
    read: UserPreferencesBackup.() -> T?,
    save: UserPreferencesBackup.(T) -> Unit,
    restore: (T) -> Unit,
): T? {
    if (this == null) return stored
    val backedUp = read()
    if (stored != null && stored != backedUp) save(stored)
    return stored ?: backedUp?.also(restore)
}

/**
 * The settings of the user, on Android and in the browser. The keys and the stored forms are the ones
 * that the released apps wrote, so keep them: enums by name, the forecast model by its API name.
 *
 * [language] is kept here only where the platform has no store of its own for it: Android keeps the
 * language in its per-app locale. A stored language that is not in [offeredLanguages] is shown as
 * [AppLanguage.SYSTEM] and left in the storage, so the choice returns once it is offered again.
 */
@Suppress("TooManyFunctions")
class UserPreferences(
    private val storage: KeyValueStorage,
    private val backup: UserPreferencesBackup? = null,
    offeredLanguages: Collection<AppLanguage> = AppLanguage.entries,
) {
    private val mutableUnitPreset = MutableStateFlow(
        loadEnum(
            UNIT_PRESET_KEY,
            UnitPreset.METRIC_KMH,
            UserPreferencesBackup::readUnitPreset,
            UserPreferencesBackup::saveUnitPreset,
        ),
    )
    private val mutableDisplayUnits = MutableStateFlow(mutableUnitPreset.value.resolveDisplayUnits())
    private val mutableThemePreference = MutableStateFlow(
        loadEnum(
            THEME_PREFERENCE_KEY,
            ThemePreference.AUTO,
            UserPreferencesBackup::readThemePreference,
            UserPreferencesBackup::saveThemePreference,
        ),
    )
    private val mutableMapLayer = MutableStateFlow(
        loadEnum(
            MAP_LAYER_KEY,
            MapLayerPreference.OPENFREEMAP,
            UserPreferencesBackup::readMapLayer,
            UserPreferencesBackup::saveMapLayer,
        ),
    )
    private val mutableStartWithFavorites = MutableStateFlow(
        loadSwitch(
            START_WITH_FAVORITES_KEY,
            UserPreferencesBackup::readStartWithFavorites,
            UserPreferencesBackup::saveStartWithFavorites,
        ),
    )
    private val mutableForecastModel = MutableStateFlow(
        backup.restoreOrBackUp(
            storage.getString(FORECAST_MODEL_KEY)?.let(ForecastModel::fromApiName),
            UserPreferencesBackup::readForecastModel,
            UserPreferencesBackup::saveForecastModel,
        ) { storage.putString(FORECAST_MODEL_KEY, it.apiName) } ?: ForecastModel.ICON_SEAMLESS,
    )
    private val mutableShowLaunchSites = MutableStateFlow(
        loadSwitch(
            SHOW_LAUNCH_SITES_KEY,
            UserPreferencesBackup::readShowLaunchSites,
            UserPreferencesBackup::saveShowLaunchSites,
        ),
    )
    private val mutableShowFoehn = MutableStateFlow(
        loadSwitch(SHOW_FOEHN_KEY, UserPreferencesBackup::readShowFoehn, UserPreferencesBackup::saveShowFoehn),
    )
    private val mutableLanguage = MutableStateFlow(
        storage.getString(LANGUAGE_KEY)
            ?.let { value -> offeredLanguages.firstOrNull { it.name == value } }
            ?: AppLanguage.SYSTEM,
    )

    val unitPreset: StateFlow<UnitPreset> = mutableUnitPreset.asStateFlow()
    val displayUnits: StateFlow<DisplayUnits> = mutableDisplayUnits.asStateFlow()
    val themePreference: StateFlow<ThemePreference> = mutableThemePreference.asStateFlow()
    val mapLayer: StateFlow<MapLayerPreference> = mutableMapLayer.asStateFlow()
    val startWithFavorites: StateFlow<Boolean> = mutableStartWithFavorites.asStateFlow()
    val forecastModel: StateFlow<ForecastModel> = mutableForecastModel.asStateFlow()
    val showLaunchSites: StateFlow<Boolean> = mutableShowLaunchSites.asStateFlow()

    /** Foehn in the forecasts of places in the Alps; on unless the user turned it off. */
    val showFoehn: StateFlow<Boolean> = mutableShowFoehn.asStateFlow()
    val language: StateFlow<AppLanguage> = mutableLanguage.asStateFlow()

    fun selectUnitPreset(value: UnitPreset) {
        mutableUnitPreset.value = value
        mutableDisplayUnits.value = value.resolveDisplayUnits()
        storage.putString(UNIT_PRESET_KEY, value.name)
        backup?.saveUnitPreset(value)
    }

    fun selectTheme(value: ThemePreference) {
        mutableThemePreference.value = value
        storage.putString(THEME_PREFERENCE_KEY, value.name)
        backup?.saveThemePreference(value)
    }

    fun selectMapLayer(value: MapLayerPreference) {
        mutableMapLayer.value = value
        storage.putString(MAP_LAYER_KEY, value.name)
        backup?.saveMapLayer(value)
    }

    fun setStartWithFavorites(value: Boolean) {
        mutableStartWithFavorites.value = value
        storage.putBoolean(START_WITH_FAVORITES_KEY, value)
        backup?.saveStartWithFavorites(value)
    }

    fun selectForecastModel(value: ForecastModel) {
        mutableForecastModel.value = value
        storage.putString(FORECAST_MODEL_KEY, value.apiName)
        backup?.saveForecastModel(value)
    }

    fun setShowLaunchSites(value: Boolean) {
        mutableShowLaunchSites.value = value
        storage.putBoolean(SHOW_LAUNCH_SITES_KEY, value)
        backup?.saveShowLaunchSites(value)
    }

    fun setShowFoehn(value: Boolean) {
        mutableShowFoehn.value = value
        storage.putBoolean(SHOW_FOEHN_KEY, value)
        backup?.saveShowFoehn(value)
    }

    fun selectLanguage(value: AppLanguage) {
        mutableLanguage.value = value
        storage.putString(LANGUAGE_KEY, value.name)
    }

    private inline fun <reified T : Enum<T>> loadEnum(
        key: String,
        default: T,
        read: UserPreferencesBackup.() -> T?,
        save: UserPreferencesBackup.(T) -> Unit,
    ): T = backup.restoreOrBackUp(
        storage.getString(key)?.let { value -> enumValues<T>().firstOrNull { it.name == value } },
        read,
        save,
    ) { storage.putString(key, it.name) } ?: default

    private inline fun loadSwitch(
        key: String,
        read: UserPreferencesBackup.() -> Boolean?,
        save: UserPreferencesBackup.(Boolean) -> Unit,
    ): Boolean = backup.restoreOrBackUp(storage.getBoolean(key), read, save) { storage.putBoolean(key, it) } ?: true

    private companion object {
        const val UNIT_PRESET_KEY = "unit_preset"
        const val THEME_PREFERENCE_KEY = "theme_preference"
        const val MAP_LAYER_KEY = "map_layer"
        const val START_WITH_FAVORITES_KEY = "start_with_favorites"
        const val FORECAST_MODEL_KEY = "selected_forecast_model"
        const val SHOW_LAUNCH_SITES_KEY = "show_launch_sites"
        const val SHOW_FOEHN_KEY = "show_foehn"
        const val LANGUAGE_KEY = "app_language"
    }
}
