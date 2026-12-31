package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.model.ENGLISH
import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.model.LaunchTextTranslation
import com.cloudbasepredictor.model.closestTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val LANGUAGE = "[a-zA-Z0-9]+(?:-[a-zA-Z0-9]+)*"
private val LANGUAGE_TAG = Regex(LANGUAGE)
private const val PART = "[a-zA-Z0-9_-]+/[a-zA-Z0-9_-]+"
val LAUNCH_TRANSLATION_PATH_PATTERN = Regex("""\.\./translations/$LANGUAGE/(?:index|$PART)\.json""")
private val PART_PATH = Regex("""$PART\.json""")
private val SHA256_PATTERN = Regex("[0-9a-f]{64}")

internal fun JsonElement?.stringOrNull(): String? = (this as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun readTranslationIndexes(translations: JsonElement?): Map<String, LaunchSiteSnapshotFile> =
    (translations as? JsonArray).orEmpty().mapNotNull { entry ->
        val item = entry as? JsonObject ?: return@mapNotNull null
        val language = item["lang"].stringOrNull()?.takeIf(LANGUAGE_TAG::matches) ?: return@mapNotNull null
        item["index"].asFile(Regex.fromLiteral("../translations/$language/index.json"))?.let { language to it }
    }.toMap()

internal fun translationFiles(index: JsonObject, language: String, sources: Set<String>): List<LaunchSiteSnapshotFile> =
    (index["files"] as JsonArray).mapNotNull { entry ->
        val item = entry as? JsonObject ?: return@mapNotNull null
        item.asFile(PART_PATH)?.takeIf { item["source"].stringOrNull() in sources }
            ?.let { LaunchSiteSnapshotFile("../translations/$language/${it.path}", it.sha256) }
    }.distinctBy { it.path }

private fun JsonElement?.asFile(pattern: Regex): LaunchSiteSnapshotFile? {
    val file = this as? JsonObject ?: return null
    val path = file["path"].stringOrNull()?.takeIf(pattern::matches)
    val hash = file["sha256"].stringOrNull()?.takeIf(SHA256_PATTERN::matches)
    return if (path != null && hash != null) LaunchSiteSnapshotFile(path, hash) else null
}

internal fun parseTranslationDocument(bytes: ByteArray, language: String, index: Boolean): JsonObject {
    val document = Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true)) as? JsonObject
    require(document != null && document["lang"].stringOrNull().equals(language, ignoreCase = true)) {
        "Invalid $language translation document."
    }
    require(if (index) document["files"] is JsonArray else hasTranslations(document)) {
        "Invalid $language translation document contents."
    }
    return document
}

private fun hasTranslations(document: JsonObject): Boolean =
    document["translations"] is JsonObject || document["machineTranslations"] is JsonObject

internal fun translationTexts(document: JsonObject, language: String): Map<String, LaunchTextTranslation> =
    (document["machineTranslations"] as? JsonObject).toTranslations(language, isMachine = true) +
        (document["translations"] as? JsonObject).toTranslations(language, isMachine = false)

private fun JsonObject?.toTranslations(language: String, isMachine: Boolean): Map<String, LaunchTextTranslation> =
    orEmpty().mapNotNull { (id, value) ->
        val text = value.stringOrNull()?.cleanText()?.takeIf(String::isNotEmpty)
        text?.let { id to LaunchTextTranslation(it, isMachine, language) }
    }.toMap()

/** One background load for the selected languages, shared by overlapping map loads. */
internal class LaunchSiteTranslations(
    private val source: LaunchSiteSnapshotSource,
    private val nowMillis: () -> Long,
) {
    private val mutex = Mutex()
    private val documentMutex = Mutex()
    private val documents = mutableMapOf<Pair<String, String>, JsonObject>()
    private val results = mutableMapOf<String, LanguageResult>()

    suspend fun load(
        manifest: LaunchSiteSnapshotManifest, preferred: String, publish: suspend (LaunchTextCatalog) -> Unit,
    ) {
        mutex.withLock {
            val indexes = manifest.translationIndexes
            val wanted = setOfNotNull(indexes.keys.closestTo(preferred), indexes.keys.closestTo(ENGLISH))
            if (source.pruneTranslations("translations", wanted)) {
                results.keys.retainAll(wanted)
                documents.keys.removeAll { (path, _) ->
                    path.removePrefix("../translations/").substringBefore('/') !in wanted
                }
            }
            val sources = manifest.sources.map { it.key }.toSet()
            val texts = mutableMapOf<String, Map<String, LaunchTextTranslation>>()
            // English can be shown while the preferred language is still loading.
            for (language in wanted.reversed()) {
                val index = indexes.getValue(language)
                val previous = results[language]
                val result = previous?.takeIf {
                    it.hash == index.sha256 && it.sources == sources && nowMillis() < it.retryAt
                } ?: loadLanguage(language, index, sources) { partial ->
                    texts[language] = partial
                    publish(LaunchTextCatalog(preferred, texts.toMap()))
                }.also { results[language] = it }
                texts[language] = result.texts
                publish(LaunchTextCatalog(preferred, texts.toMap()))
            }
            if (wanted.isEmpty()) publish(LaunchTextCatalog(preferred))
        }
    }

    private suspend fun loadLanguage(
        language: String,
        index: LaunchSiteSnapshotFile,
        sources: Set<String>,
        progress: suspend (Map<String, LaunchTextTranslation>) -> Unit,
    ): LanguageResult = coroutineScope {
        val currentIndex = read(index, language, index = true)
        val localIndex = currentIndex ?: read(index, language, index = true, localOnly = true)
        val parts = localIndex?.let { translationFiles(it, language, sources) }.orEmpty()
        if (currentIndex != null) pruneLanguage(language, parts + index)
        var complete = currentIndex != null
        val texts = mutableMapOf<String, LaunchTextTranslation>()
        val batches = parts.chunked(PARALLEL_FILES)
        for ((position, batch) in batches.withIndex()) {
            batch.map { part ->
                async {
                    val current = currentIndex?.let { read(part, language, index = false) }
                    current to (current ?: read(part, language, index = false, localOnly = true))
                }
            }.awaitAll().forEach { (current, document) ->
                if (current == null) complete = false
                document?.let { texts.mergeTranslations(translationTexts(it, language)) }
            }
            if (position != batches.lastIndex) progress(texts.toMap())
        }
        val retryAt = if (complete) Long.MAX_VALUE else nowMillis() + LAUNCH_SITE_RECHECK_MILLIS
        LanguageResult(index.sha256, sources, texts, retryAt)
    }

    private suspend fun pruneLanguage(language: String, files: List<LaunchSiteSnapshotFile>) {
        val prefix = "../translations/$language/"
        source.pruneTranslations("translations/$language", files.map { it.path.removePrefix(prefix) }.toSet())
        val listed = files.map { it.path to it.sha256 }.toSet()
        documents.keys.removeAll { (path, hash) -> path.startsWith(prefix) && (path to hash) !in listed }
    }

    private suspend fun read(
        file: LaunchSiteSnapshotFile, language: String, index: Boolean, localOnly: Boolean = false,
    ): JsonObject? {
        val key = file.path to file.sha256
        return documentMutex.withLock { documents[key] } ?: runCatching {
            source.loadTranslationFile(file, localOnly) { parseTranslationDocument(it, language, index) }
        }.onFailure { if (it is CancellationException || it.isFatalRuntimeError()) throw it }
            .getOrNull()?.also { if (!localOnly) documentMutex.withLock { documents[key] = it } }
    }

    private class LanguageResult(
        val hash: String,
        val sources: Set<String>,
        val texts: Map<String, LaunchTextTranslation>,
        val retryAt: Long,
    )
}

private fun MutableMap<String, LaunchTextTranslation>.mergeTranslations(texts: Map<String, LaunchTextTranslation>) {
    texts.forEach { (id, text) ->
        val existing = this[id]
        if (existing == null || existing.isMachine && !text.isMachine) this[id] = text
    }
}

private const val PARALLEL_FILES = 6
