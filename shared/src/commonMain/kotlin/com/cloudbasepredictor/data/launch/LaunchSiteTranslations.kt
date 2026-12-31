package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.model.ENGLISH
import com.cloudbasepredictor.model.LaunchTextTranslation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val INDEX_PATH = Regex.fromLiteral("../translations/en/index.json")
internal val TRANSLATION_SEGMENT = Regex("[a-zA-Z0-9_-]+")
private val PART_PATH = Regex("""${TRANSLATION_SEGMENT.pattern}/${TRANSLATION_SEGMENT.pattern}\.json""")
private val SHA256_PATTERN = Regex("[0-9a-f]{64}")
val LAUNCH_TRANSLATION_PATH_PATTERN = Regex("""\.\./translations/en/(?:index\.json|${PART_PATH.pattern})""")

internal fun JsonElement?.stringOrNull(): String? =
    (this as? JsonPrimitive)?.takeIf { it.isString }?.content

internal fun readEnglishTranslationIndex(translations: JsonElement?): LaunchSiteSnapshotFile? =
    (translations as? JsonArray)?.firstNotNullOfOrNull { entry ->
        (entry as? JsonObject)?.takeIf { it["lang"].stringOrNull() == ENGLISH }
            ?.get("index").asFile(INDEX_PATH)
    }

internal class LaunchSiteTranslationPart(
    val source: String,
    val area: String,
    val file: LaunchSiteSnapshotFile,
)

internal fun parseEnglishTranslationIndex(bytes: ByteArray): List<LaunchSiteTranslationPart> {
    val index = parseEnglishTranslationObject(bytes)
    val entries = requireNotNull(index["files"] as? JsonArray) { "Invalid English launch-site translation index." }
    return entries.mapNotNull { entry ->
        val objectEntry = entry as? JsonObject ?: return@mapNotNull null
        val source = objectEntry["source"].stringOrNull()?.takeIf(TRANSLATION_SEGMENT::matches)
            ?: return@mapNotNull null
        val area = objectEntry["area"].stringOrNull()?.takeIf(TRANSLATION_SEGMENT::matches) ?: return@mapNotNull null
        objectEntry.asFile(PART_PATH)?.let {
            LaunchSiteTranslationPart(source, area, LaunchSiteSnapshotFile("../translations/en/${it.path}", it.sha256))
        }
    }
}

private fun JsonElement?.asFile(pathPattern: Regex): LaunchSiteSnapshotFile? {
    val file = this as? JsonObject ?: return null
    val path = file["path"].stringOrNull()?.takeIf(pathPattern::matches)
    val hash = file["sha256"].stringOrNull()?.takeIf(SHA256_PATTERN::matches)
    return if (path != null && hash != null) LaunchSiteSnapshotFile(path, hash) else null
}

internal fun parseEnglishTranslations(bytes: ByteArray): Map<String, LaunchTextTranslation> {
    val part = parseEnglishTranslationObject(bytes)
    val human = part["translations"] as? JsonObject
    val machine = part["machineTranslations"] as? JsonObject
    require(human != null || machine != null) { "Invalid English launch-site translations." }
    return machine.toTranslations(isMachine = true) + human.toTranslations(isMachine = false)
}

private fun JsonObject?.toTranslations(isMachine: Boolean): Map<String, LaunchTextTranslation> =
    orEmpty().mapNotNull { (id, value) ->
        val text = value.stringOrNull()?.cleanText()?.takeIf(String::isNotEmpty)
        text?.let { id to LaunchTextTranslation(it, isMachine) }
    }.toMap()

private fun parseEnglishTranslationObject(bytes: ByteArray): JsonObject {
    val content = Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true)) as? JsonObject
    return requireNotNull(content?.takeIf { it["lang"].stringOrNull() == ENGLISH }) {
        "Expected an English launch-site translation document."
    }
}

/** Holds the English index and the area files opened against it. Failed reads leave no cache entry. */
internal class LaunchSiteTranslations(private val source: LaunchSiteSnapshotSource) {
    private val mutex = Mutex()
    private var indexHash: String? = null
    private var parts = emptyList<LaunchSiteTranslationPart>()
    private val loaded = mutableMapOf<Pair<String, String>, Map<String, LaunchTextTranslation>>()

    suspend fun load(manifest: LaunchSiteSnapshotManifest, area: String): Map<String, LaunchTextTranslation> {
        val index = manifest.englishTranslationIndex ?: return emptyMap()
        return mutex.withLock {
            val read = loadIndex(index)
            val currentIndex = index.takeIf { read.isCurrent }
            val sources = manifest.sources.map { it.key }.toSet()
            val translations = mutableMapOf<String, LaunchTextTranslation>()
            read.value.filter { it.area == area && it.source in sources }.forEach { part ->
                val key = part.file.path to part.file.sha256
                val texts = loaded[key] ?: runCatching {
                    source.loadTranslationFile(currentIndex, part.file, ::parseEnglishTranslations)
                }.onFailure { if (it is CancellationException || it.isFatalRuntimeError()) throw it }
                    .getOrNull()?.let { result ->
                        result.value.also { if (result.isCurrent) loaded[key] = it }
                    }.orEmpty()
                texts.forEach { (id, text) ->
                    val existing = translations[id]
                    if (existing == null || existing.isMachine && !text.isMachine) translations[id] = text
                }
            }
            translations
        }
    }

    private suspend fun loadIndex(
        index: LaunchSiteSnapshotFile,
    ): LaunchSiteTranslationRead<List<LaunchSiteTranslationPart>> {
        if (indexHash == index.sha256) return LaunchSiteTranslationRead(parts)
        return source.loadTranslationFile(index, index, ::parseEnglishTranslationIndex).also { read ->
            if (read.isCurrent) {
                val fresh = read.value
                val listed = fresh.map { it.file.path to it.file.sha256 }.toSet()
                loaded.keys.retainAll(listed)
                source.retainTranslationFiles(index, fresh.map { it.file.path }.toSet() + index.path)
                parts = fresh
                indexHash = index.sha256
            }
        }
    }
}
