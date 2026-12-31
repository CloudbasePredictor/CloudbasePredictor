package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.model.LaunchTextLanguages
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/**
 * For which languages the user wants the machine translations of launch texts, on Android and in the browser; it
 * holds for every launch. Any other pair of languages shows the original. A storage that fails keeps the choice for
 * this session. Every change starts from the stored pairs, so that two open tabs do not overwrite each other's.
 */
class LaunchTextTranslationStore(
    private val storage: KeyValueStorage,
) {
    private val state = MutableStateFlow(read().orEmpty())

    /** The pairs of languages whose translation is shown. */
    val translated: StateFlow<Set<LaunchTextLanguages>> = state.asStateFlow()

    fun choose(languages: Set<LaunchTextLanguages>, isTranslated: Boolean) {
        val stored = read() ?: state.value
        val next = if (isTranslated) stored + languages else stored - languages
        state.value = next
        runCatching { storage.putString(STORAGE_KEY, json.encodeToString(next)) }
    }

    /** Shows what another tab has changed. */
    fun onStorageChanged() {
        read()?.let { state.value = it }
    }

    /** The stored pairs, none when they are damaged; null when the storage fails. */
    private fun read(): Set<LaunchTextLanguages>? =
        runCatching { storage.getString(STORAGE_KEY) }.map { it?.let(::decode).orEmpty() }.getOrNull()

    private fun decode(text: String): Set<LaunchTextLanguages> =
        runCatching { json.decodeFromString<Set<LaunchTextLanguages>>(text) }.getOrDefault(emptySet())

    companion object {
        internal const val STORAGE_KEY = "launch_text_translations"
        private val json = Json { ignoreUnknownKeys = true }
    }
}
