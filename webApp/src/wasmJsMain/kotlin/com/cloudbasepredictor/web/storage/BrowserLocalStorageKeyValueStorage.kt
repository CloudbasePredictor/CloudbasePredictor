@file:Suppress("ReturnCount")

package com.cloudbasepredictor.web.storage

import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.data.storage.ResilientKeyValueStorage
import com.cloudbasepredictor.data.storage.StorageUnavailableException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.w3c.dom.Storage

const val DEFAULT_USER_STATE_STORAGE_KEY = "cbp.kmp.user-state"

private const val USER_STATE_SCHEMA_VERSION = 1
private const val LEGACY_SETTINGS_STORAGE_KEY = "cbp.settings.v1"
private const val UNIT_PRESET_KEY = "unit_preset"
private const val THEME_PREFERENCE_KEY = "theme_preference"

/** Schema-versioned localStorage implementation for small browser preferences. */
class BrowserLocalStorageKeyValueStorage(
    private val storageKey: String = DEFAULT_USER_STATE_STORAGE_KEY,
    /** Settings of an older version to take over once; null for a document that is not the preferences. */
    private val legacySettingsKey: String? = LEGACY_SETTINGS_STORAGE_KEY,
    storage: Storage? = browserLocalStorageOrNull(),
) : KeyValueStorage {
    private val durable = DurableLocalStorageKeyValueStorage(storageKey, storage)
    private val delegate = ResilientKeyValueStorage(durable)

    init {
        migrateLegacySettingsIfNeeded(storage)
    }

    override fun contains(key: String): Boolean = delegate.contains(key)
    override fun getString(key: String): String? = delegate.getString(key)
    override fun getBoolean(key: String): Boolean? = delegate.getBoolean(key)
    override fun getFloat(key: String): Float? = delegate.getFloat(key)
    override fun putString(key: String, value: String) = delegate.putString(key, value)
    override fun putBoolean(key: String, value: Boolean) = delegate.putBoolean(key, value)
    override fun putFloat(key: String, value: Float) = delegate.putFloat(key, value)
    override fun remove(key: String) = delegate.remove(key)

    private fun migrateLegacySettingsIfNeeded(storage: Storage?) {
        if (storage == null || legacySettingsKey == null) return
        try {
            val legacy = storage.getItemSafely(legacySettingsKey)?.let(::decodeLegacySettings) ?: return
            val values = listOf(UNIT_PRESET_KEY to legacy.unitPreset, THEME_PREFERENCE_KEY to legacy.themePreference)
                .mapNotNull { (key, value) -> value?.let { key to it } }
            values.forEach { (key, value) -> if (!delegate.contains(key)) delegate.putString(key, value) }
            if (values.isNotEmpty() && values.all { (key, _) -> durable.contains(key) }) {
                storage.removeItemSafely(legacySettingsKey)
            }
        } catch (_: BrowserStorageException) {
            // A later session can safely retry.
        } catch (_: StorageUnavailableException) {
            // The values last for this session; the older document stays for the next one.
        }
    }
}

private class DurableLocalStorageKeyValueStorage(
    private val storageKey: String,
    private val storage: Storage?,
) : KeyValueStorage {
    override fun contains(key: String): Boolean {
        val state = readState()
        return key in state.strings || key in state.booleans || key in state.floats
    }

    override fun getString(key: String): String? = readState().strings[key]
    override fun getBoolean(key: String): Boolean? = readState().booleans[key]
    override fun getFloat(key: String): Float? = readState().floats[key]

    override fun putString(key: String, value: String) {
        val state = readState()
        writeState(
            state.copy(
                strings = state.strings + (key to value),
                booleans = state.booleans - key,
                floats = state.floats - key,
            ),
        )
    }

    override fun putBoolean(key: String, value: Boolean) {
        val state = readState()
        writeState(
            state.copy(
                strings = state.strings - key,
                booleans = state.booleans + (key to value),
                floats = state.floats - key,
            ),
        )
    }

    override fun putFloat(key: String, value: Float) {
        if (!value.isFinite()) {
            throw StorageUnavailableException("Non-finite floats cannot be persisted as JSON")
        }
        val state = readState()
        writeState(
            state.copy(
                strings = state.strings - key,
                booleans = state.booleans - key,
                floats = state.floats + (key to value),
            ),
        )
    }

    override fun remove(key: String) {
        val state = readState()
        if (key !in state.strings && key !in state.booleans && key !in state.floats) return
        writeState(
            state.copy(
                strings = state.strings - key,
                booleans = state.booleans - key,
                floats = state.floats - key,
            ),
        )
    }

    private fun readState(): UserState {
        val availableStorage = storage
            ?: throw StorageUnavailableException("Browser localStorage is unavailable")
        val raw = try {
            availableStorage.getItemSafely(storageKey)
        } catch (cause: BrowserStorageException) {
            throw StorageUnavailableException(cause.message ?: "Browser localStorage is unavailable", cause)
        }
        val decoded = raw?.let(::decodeUserState) ?: return UserState()
        if (!decoded.isComplete) availableStorage.backUpUnreadable(storageKey, raw)
        return decoded.state
    }

    private fun writeState(state: UserState) {
        val availableStorage = storage
            ?: throw StorageUnavailableException("Browser localStorage is unavailable")
        val encoded = encodeUserState(state)
        try {
            availableStorage.setItemSafely(storageKey, encoded)
        } catch (cause: BrowserStorageException) {
            throw StorageUnavailableException(cause.message ?: "Browser localStorage is unavailable", cause)
        }
        if (readState() != state) {
            throw StorageUnavailableException("Browser localStorage write could not be verified")
        }
    }
}

private data class UserState(
    val strings: Map<String, String> = emptyMap(),
    val booleans: Map<String, Boolean> = emptyMap(),
    val floats: Map<String, Float> = emptyMap(),
)

private data class LegacySettings(
    val unitPreset: String?,
    val themePreference: String?,
)

private class DecodedUserState(val state: UserState, val isComplete: Boolean)

/** Skips what cannot be read, so that it does not stop the browser from saving; throws for a newer version. */
private fun decodeUserState(raw: String): DecodedUserState {
    val root = try {
        Json.parseToJsonElement(raw).jsonObject
    } catch (_: IllegalArgumentException) {
        return DecodedUserState(UserState(), isComplete = false)
    }
    val schemaVersion = (root["schemaVersion"] as? JsonPrimitive)?.intOrNull
    if (schemaVersion != null && schemaVersion > USER_STATE_SCHEMA_VERSION) {
        throw StorageUnavailableException("Browser user state was written by a newer version")
    }
    val maps = listOf("strings", "booleans", "floats").map { name -> root[name] as? JsonObject }
    val (strings, booleans, floats) = maps
    val state = UserState(
        strings = strings.decodeValues { it.takeIf(JsonPrimitive::isString)?.contentOrNull },
        booleans = booleans.decodeValues { it.takeUnless(JsonPrimitive::isString)?.booleanOrNull },
        floats = floats.decodeValues { it.takeUnless(JsonPrimitive::isString)?.floatOrNull?.takeIf(Float::isFinite) },
    )
    val decodedCount = state.strings.size + state.booleans.size + state.floats.size
    return DecodedUserState(
        state = state,
        isComplete = schemaVersion == USER_STATE_SCHEMA_VERSION && maps.sumOf { it?.size ?: -1 } == decodedCount,
    )
}

private fun <T : Any> JsonObject?.decodeValues(decode: (JsonPrimitive) -> T?): Map<String, T> =
    orEmpty().mapNotNull { (key, value) -> (value as? JsonPrimitive)?.let(decode)?.let { key to it } }.toMap()

private fun encodeUserState(state: UserState): String {
    return buildJsonObject {
        put("schemaVersion", JsonPrimitive(USER_STATE_SCHEMA_VERSION))
        put("strings", JsonObject(state.strings.mapValues { JsonPrimitive(it.value) }))
        put("booleans", JsonObject(state.booleans.mapValues { JsonPrimitive(it.value) }))
        put("floats", JsonObject(state.floats.mapValues { JsonPrimitive(it.value) }))
    }.toString()
}

private fun decodeLegacySettings(raw: String): LegacySettings? {
    return try {
        val root = Json.parseToJsonElement(raw).jsonObject
        if (root["schemaVersion"]?.jsonPrimitive?.intOrNull != 1) return null
        val settings = root["settings"]?.jsonObject ?: return null
        val unitPreset = settings["unitPreset"]
            ?.jsonPrimitive
            ?.takeIf(JsonPrimitive::isString)
            ?.contentOrNull
            ?.takeIf { it in LEGACY_UNIT_PRESETS }
        val themePreference = settings["themeMode"]
            ?.jsonPrimitive
            ?.takeIf(JsonPrimitive::isString)
            ?.contentOrNull
            ?.let(LEGACY_THEME_MODES::get)
        LegacySettings(unitPreset, themePreference)
    } catch (_: IllegalArgumentException) {
        null
    }
}

private val LEGACY_UNIT_PRESETS = setOf("METRIC_KMH", "METRIC_MPS", "IMPERIAL", "AVIATION")
private val LEGACY_THEME_MODES = mapOf("system" to "AUTO", "light" to "LIGHT", "dark" to "DARK")
