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
    document["translations"] is JsonObject || document["machineTranslations"] is JsonObject ||
        document["outdatedTranslations"] is JsonObject

internal fun translationTexts(document: JsonObject, language: String): Map<String, LaunchTextTranslation> =
    (document["outdatedTranslations"] as? JsonObject).toOutdatedTranslations(language) +
        (document["machineTranslations"] as? JsonObject).toTranslations(language, isMachine = true) +
        (document["translations"] as? JsonObject).toTranslations(language, isMachine = false)

private fun JsonObject?.toTranslations(language: String, isMachine: Boolean): Map<String, LaunchTextTranslation> =
    orEmpty().mapNotNull { (id, value) ->
        val text = value.stringOrNull()?.cleanText()?.takeIf(String::isNotEmpty)
        text?.let { id to LaunchTextTranslation(it, isMachine, language) }
    }.toMap()

private fun JsonObject?.toOutdatedTranslations(language: String): Map<String, LaunchTextTranslation> =
    orEmpty().mapNotNull { (id, value) ->
        val entry = value as? JsonObject ?: return@mapNotNull null
        val text = entry["text"].stringOrNull()?.cleanText()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
        val by = entry["by"].stringOrNull() ?: return@mapNotNull null
        id to LaunchTextTranslation(
            text = text,
            isMachine = by != "person",
            language = language,
            isOutdated = true,
            originalLanguage = entry["originalLang"].stringOrNull()?.takeIf(LANGUAGE_TAG::matches),
        )
    }.toMap()

/** One background load for the selected languages, shared by overlapping map loads. */
internal class LaunchSiteTranslations(
    private val source: LaunchSiteSnapshotSource,
    private val nowMillis: () -> Long,
) {
    private val mutex = Mutex()
    private val results = mutableMapOf<String, LanguageResult>()

    suspend fun load(
        manifest: LaunchSiteSnapshotManifest, preferred: String, publish: suspend (LaunchTextCatalog) -> Unit,
    ) = mutex.withLock {
        val indexes = manifest.translationIndexes
        val wanted = setOfNotNull(indexes.keys.closestTo(ENGLISH), indexes.keys.closestTo(preferred))
        if (source.pruneTranslations("translations", wanted)) results.keys.retainAll(wanted)
        val sources = manifest.sources.map { it.key }.toSet()
        val texts = wanted.associateWith { results[it]?.texts.orEmpty() }.toMutableMap()
        val due = wanted.filterNot { language ->
            results[language]?.isCurrent(indexes.getValue(language).sha256, sources, nowMillis()) == true
        }
        // What is held already does not wait for a load.
        if (due.isEmpty() || texts.values.any { it.isNotEmpty() }) publish(LaunchTextCatalog(preferred, texts.toMap()))
        for (language in due) {
            val result = loadLanguage(language, indexes.getValue(language), sources, results[language])
            results[language] = result
            texts[language] = result.texts
            publish(LaunchTextCatalog(preferred, texts.toMap()))
        }
    }

    private suspend fun loadLanguage(
        language: String, index: LaunchSiteSnapshotFile, sources: Set<String>, previous: LanguageResult?,
    ): LanguageResult = coroutineScope {
        fun parse(bytes: ByteArray) = parseTranslationDocument(bytes, language, index = true)
        val current = previous?.takeIf { it.hash == index.sha256 }?.index ?: read(index, false, ::parse)
        val parts = (current ?: read(index, true, ::parse))?.let { translationFiles(it, language, sources) }.orEmpty()
        if (current != null) {
            val keep = (parts + index).map { it.path.removePrefix("../translations/$language/") }.toSet()
            source.pruneTranslations("translations/$language", keep)
        }
        val files = previous?.files.orEmpty().toMutableMap()
        for (batch in parts.chunked(PARALLEL_FILES)) {
            batch.map { file ->
                val old = files[file.path]
                async { file.path to loadFile(language, file, old, current != null) }
            }.awaitAll().forEach { (path, file) -> if (file != null) files[path] = file }
        }
        val complete = current != null && parts.all { files[it.path]?.hash == it.sha256 }
        if (complete) files.keys.retainAll(parts.map { it.path }.toSet())
        val retryAt = if (complete) Long.MAX_VALUE else nowMillis() + LAUNCH_SITE_RECHECK_MILLIS
        LanguageResult(index.sha256, sources, current, files, retryAt)
    }

    private suspend fun loadFile(
        language: String, file: LaunchSiteSnapshotFile, old: FileTexts?, online: Boolean,
    ): FileTexts? {
        if (old?.hash == file.sha256) return old
        fun parse(bytes: ByteArray) =
            translationTexts(parseTranslationDocument(bytes, language, index = false), language)
        val current = if (online) read(file, false, ::parse)?.let { FileTexts(file.sha256, it) } else null
        return current ?: old ?: read(file, true, ::parse)?.let { FileTexts(null, it) }
    }

    private suspend fun <T : Any> read(file: LaunchSiteSnapshotFile, localOnly: Boolean, parse: (ByteArray) -> T): T? =
        runCatching { source.loadTranslationFile(file, localOnly, parse) }
            .onFailure { if (it is CancellationException || it.isFatalRuntimeError()) throw it }.getOrNull()

    private class LanguageResult(
        val hash: String,
        val sources: Set<String>,
        val index: JsonObject?,
        val files: Map<String, FileTexts>,
        val retryAt: Long,
    ) {
        val texts = buildMap { files.values.forEach { mergeTranslations(it.texts) } }

        fun isCurrent(hash: String, sources: Set<String>, now: Long): Boolean =
            this.hash == hash && this.sources == sources && now < retryAt
    }

    private class FileTexts(val hash: String?, val texts: Map<String, LaunchTextTranslation>)
}

private fun MutableMap<String, LaunchTextTranslation>.mergeTranslations(texts: Map<String, LaunchTextTranslation>) {
    texts.forEach { (id, text) ->
        val existing = this[id]
        if (existing == null || text.isPreferredTo(existing)) this[id] = text
    }
}

private fun LaunchTextTranslation.isPreferredTo(other: LaunchTextTranslation): Boolean =
    if (isOutdated != other.isOutdated) !isOutdated else !isMachine && other.isMachine

private const val PARALLEL_FILES = 4
