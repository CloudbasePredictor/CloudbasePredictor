package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.data.storage.KeyValueStorage
import com.cloudbasepredictor.model.LaunchTextLanguages
import kotlin.test.Test
import kotlin.test.assertEquals

class LaunchTextTranslationStoreTest {
    private val storage = InMemoryKeyValueStorage()
    private val store = LaunchTextTranslationStore(storage)
    private val frenchToEnglish = LaunchTextLanguages(original = "fr", translation = "en")
    private val frenchToGerman = LaunchTextLanguages(original = "fr", translation = "de")
    private val unknownToEnglish = LaunchTextLanguages(original = null, translation = "en")

    @Test
    fun theOriginalIsTheDefault_andAChoiceHoldsForItsPairsOnly() {
        assertEquals(emptySet(), store.translated.value)

        store.choose(setOf(frenchToEnglish, unknownToEnglish), isTranslated = true)
        store.choose(setOf(frenchToGerman), isTranslated = true)
        store.choose(setOf(frenchToEnglish), isTranslated = false)

        assertEquals(setOf(unknownToEnglish, frenchToGerman), store.translated.value)
    }

    @Test
    fun theChoiceSurvivesARestart() {
        store.choose(setOf(frenchToEnglish, unknownToEnglish), isTranslated = true)
        assertEquals(
            setOf(frenchToEnglish, unknownToEnglish),
            LaunchTextTranslationStore(storage).translated.value,
        )

        store.choose(setOf(frenchToEnglish), isTranslated = false)
        assertEquals(setOf(unknownToEnglish), LaunchTextTranslationStore(storage).translated.value)
    }

    @Test
    fun aDamagedStorage_givesTheOriginals_andIsReplaced() {
        for (damaged in listOf("{not json", """["fr"]""", """[{"original":"fr"}]""", "")) {
            storage.putString(LaunchTextTranslationStore.STORAGE_KEY, damaged)
            assertEquals(emptySet(), LaunchTextTranslationStore(storage).translated.value, damaged)
        }

        store.choose(setOf(frenchToEnglish), isTranslated = true)

        assertEquals(setOf(frenchToEnglish), LaunchTextTranslationStore(storage).translated.value)
    }

    @Test
    fun aStorageThatFails_keepsTheChoiceForThisSession() {
        val failing = object : KeyValueStorage by storage {
            override fun getString(key: String): String? = error("no storage")
            override fun putString(key: String, value: String) = error("no storage")
        }
        val session = LaunchTextTranslationStore(failing)

        session.choose(setOf(frenchToEnglish), isTranslated = true)
        session.choose(setOf(frenchToGerman), isTranslated = true)

        assertEquals(setOf(frenchToEnglish, frenchToGerman), session.translated.value)
    }

    @Test
    fun twoTabs_keepEachOthersChoices() {
        val otherTab = LaunchTextTranslationStore(storage)
        otherTab.choose(setOf(frenchToGerman), isTranslated = true)

        store.choose(setOf(frenchToEnglish), isTranslated = true)
        otherTab.onStorageChanged()

        assertEquals(setOf(frenchToGerman, frenchToEnglish), store.translated.value)
        assertEquals(setOf(frenchToGerman, frenchToEnglish), otherTab.translated.value)
    }
}
