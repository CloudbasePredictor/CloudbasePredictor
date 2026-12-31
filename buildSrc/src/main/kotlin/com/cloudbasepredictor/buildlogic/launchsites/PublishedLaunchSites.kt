package com.cloudbasepredictor.buildlogic.launchsites

import java.security.MessageDigest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** The published launch sites cannot be used, and the same address will not have better ones in a moment. */
class UnusableLaunchSitesException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** The files for the APK by their path below the folder of the launch sites. */
class BundledLaunchSites(
    val files: Map<String, ByteArray>,
    /** How many tiles are not the published ones byte for byte; the app downloads those again when it shows them. */
    val differentTiles: Int,
)

/** A file of the set as its manifest lists it. */
class PublishedFile(val path: String, val bytes: Int, val sha256: String) {
    fun isIn(content: ByteArray): Boolean = content.size == bytes && sha256(content) == sha256
}

/**
 * The manifest of the combined launch-site database, format 2. The app reads the launches as tiles of 2 by 2 degrees;
 * the build makes them from [geoJson], one file with the same records. They come out as the published files byte for
 * byte, so the app can tell from the hashes of a newer manifest which of its tiles are still current. If the published
 * files ever get another order of records or fields, the content is still right and only the hashes differ.
 */
class PublishedLaunchSites private constructor(private val manifest: JsonObject) {
    private val launches = manifest.part("launches").jsonObject
    private val tiles = launches.part("tiles").jsonArray.map { Tile(it.jsonObject) }
    val geoJson = file("geojson", GEOJSON_PATH)
    val names = file("names", NAMES_PATH)
    val otherNames = file("otherNames", NAMES_PATH)

    fun englishIndex(): PublishedFile? = readable {
        (manifest["translations"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            .firstOrNull { it["lang"] == JsonPrimitive("en") }
            ?.part("index")?.jsonObject?.toFile(Regex.fromLiteral("../translations/en/index.json"))
    }

    fun englishFiles(index: ByteArray): List<PublishedFile> = readable {
        val document = Json.parseToJsonElement(index.decodeToString()).jsonObject
        ensure(document.text("lang") == "en") { "the English translation index names another language" }
        val sources = manifest.part("sources").jsonArray.map { it.jsonObject.text("key") }.toSet()
        document.part("files").jsonArray.map { it.jsonObject }
            .filter { it.text("source") in sources }.map { it.toFile(TRANSLATION_PART_PATH) }
            .distinctBy { it.path }
    }

    private fun file(name: String, allowedPath: Regex) = launches.part(name).jsonObject.toFile(allowedPath)

    /**
     * The files for the APK. The contents are those of [geoJson], [names] and [otherNames] and have been compared with
     * their hashes. Throws [UnusableLaunchSitesException] when anything is not as the app needs it.
     */
    fun bundle(geoJson: ByteArray, names: ByteArray, otherNames: ByteArray, minLaunches: Int): BundledLaunchSites =
        readable {
            val sourceKeys = checkManifest(minLaunches)
            val records = Json.parseToJsonElement(geoJson.decodeToString()).jsonObject
                .part("features").jsonArray.map { record(it.jsonObject) }
            val ids = checkRecords(records, sourceKeys)
            checkNames(names.decodeToString(), ids)
            ensure(otherNames.decodeToString().startsWith("id\tname\n")) { "the other names do not start with their columns" }
            val contents = buildTiles(records)
            val files = contents.mapKeys { (tile, _) -> tile.file.path } + mapOf(
                this.names.path to names,
                this.otherNames.path to otherNames,
                MANIFEST_PATH to bundledManifest(contents),
            )
            BundledLaunchSites(files, contents.count { (tile, content) -> !tile.file.isIn(content) })
        }

    /** Returns the keys of the sources. */
    private fun checkManifest(minLaunches: Int): Set<String> {
        // The app compares the dates as texts, so all must have the same form.
        val generatedAt = manifest.text("generatedAt")
        ensure(DATE.matches(generatedAt)) { "generatedAt has another form: $generatedAt" }
        val count = launches.part("count").jsonPrimitive.int
        ensure(count >= minLaunches) { "$count launches are below the minimum of $minLaunches" }
        return manifest.part("sources").jsonArray.map { source ->
            listOf("key", "name", "attributionShort").map { name ->
                source.jsonObject.text(name).also { ensure(it.isNotBlank()) { "a source has no $name" } }
            }.first()
        }.toSet()
    }

    /** Returns the ids of the launches. */
    private fun checkRecords(records: List<JsonObject>, sourceKeys: Set<String>): Set<String> {
        val count = launches.part("count").jsonPrimitive.int
        ensure(records.size == count) { "${records.size} launches, the manifest says $count" }
        val ids = HashSet<String>()
        records.forEach { record ->
            val id = record.text("id")
            ensure(ids.add(id)) { "$id is there twice" }
            val members = record.part("members").jsonArray.map { it.jsonPrimitive.content }
            ensure(id in members && members.all { it.substringBefore(':') in sourceKeys }) {
                "$id has records of unknown sources: $members"
            }
        }
        return ids
    }

    private fun checkNames(text: String, ids: Set<String>) {
        ensure(NAMES_HEAD.matchesAt(text, 0)) { "the names do not start with their format, source and licence" }
        val rows = text.lineSequence().filter { it.isNotEmpty() && !it.startsWith("#") }.toList()
        val count = launches.part("names").jsonObject.part("entryCount").jsonPrimitive.int
        ensure(rows.size == count) { "${rows.size} names, the manifest says $count" }
        val named = HashSet<String>()
        rows.forEach { row ->
            val id = row.substringBefore('\t')
            ensure(id in ids) { "the names have an unknown launch: $row" }
            ensure(named.add(id)) { "the names have launch $id twice" }
        }
    }

    private fun buildTiles(records: List<JsonObject>): Map<Tile, ByteArray> {
        val byTile = records.groupBy { record ->
            val lat = record.number("lat")
            val lon = record.number("lon")
            tiles.firstOrNull { it.contains(lat, lon) }
                ?: throw UnusableLaunchSitesException("${record.text("id")} is in no tile")
        }
        return tiles.associateWith { tile ->
            val sites = byTile[tile].orEmpty().sortedBy { it.text("id") }
            ensure(sites.size == tile.count) {
                "${sites.size} launches in ${tile.file.path}, the manifest says ${tile.count}"
            }
            "${JsonObject(mapOf("launches" to JsonArray(sites)))}\n".encodeToByteArray()
        }
    }

    /** Lists [contents] as they are, without what the app does not read, the landing places and the downloads. */
    private fun bundledManifest(contents: Map<Tile, ByteArray>): ByteArray {
        val tiles = contents.map { (tile, content) ->
            JsonObject(
                tile.entry + mapOf("bytes" to JsonPrimitive(content.size), "sha256" to JsonPrimitive(sha256(content))),
            )
        }
        val launches = this.launches - setOf("ids", "geojson", "csv") + ("tiles" to JsonArray(tiles))
        val bundled = manifest - "landings" + ("launches" to JsonObject(launches))
        return "${JsonObject(bundled)}\n".encodeToByteArray()
    }

    private class Tile(val entry: JsonObject) {
        val file = entry.toFile(TILE_PATH)
        val count = entry.part("count").jsonPrimitive.int
        private val south = entry.number("south")
        private val west = entry.number("west")
        private val north = entry.number("north")
        private val east = entry.number("east")

        /** The pole and the date line belong to the last tile before them. */
        fun contains(lat: Double, lon: Double): Boolean =
            lat >= south && lon >= west && (lat < north || lat == MAX_LATITUDE) && (lon < east || lon == MAX_LONGITUDE) &&
                lat <= north && lon <= east
    }

    companion object {
        const val MANIFEST_PATH = "manifest.json"

        // The app refuses other paths; none of these leaves the folder of the assets.
        private val TILE_PATH = Regex("""launches/\d{1,3}/\d{1,3}\.json""")
        private val NAMES_PATH = Regex("""launches/[a-z-]+\.tsv""")
        private val GEOJSON_PATH = Regex("""[a-z-]+\.geojson""")
        private val DATE = Regex("""\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d\.\d{3}Z""")
        private val NAMES_HEAD = Regex("""#launch-site-names\t1\n#source\t\S.*\n#license\t\S.*\n""")
        private val TRANSLATION_PART_PATH = Regex("""[a-zA-Z0-9_-]+/[a-zA-Z0-9_-]+\.json""")
        private const val MAX_LATITUDE = 90.0
        private const val MAX_LONGITUDE = 180.0

        fun parse(manifest: ByteArray): PublishedLaunchSites = readable {
            val parsed = Json.parseToJsonElement(manifest.decodeToString()).jsonObject
            val version = parsed["schemaVersion"]
            ensure(version?.toString() == "2") { "the manifest has the format $version, not 2" }
            ensure(parsed.text("set") == "combined-by-sa") { "the manifest has an unexpected set" }
            PublishedLaunchSites(parsed)
        }

        /** A launch as the tiles have it. Numbers and texts stay as they are written in the feature. */
        private fun record(feature: JsonObject): JsonObject {
            val properties = feature.part("properties").jsonObject
            val (lon, lat) = feature.part("geometry").jsonObject.part("coordinates").jsonArray
                .also { ensure(it.size >= 2) { "a launch has no position" } }
            return JsonObject(
                buildMap {
                    put("id", feature.part("id"))
                    listOf("name", "otherNames").forEach { key -> properties[key]?.let { put(key, it) } }
                    put("lat", lat)
                    put("lon", lon)
                    properties.forEach { (key, value) -> putIfAbsent(key, value) }
                },
            )
        }

        private fun JsonObject.toFile(allowedPath: Regex): PublishedFile {
            val path = text("path")
            ensure(allowedPath.matches(path)) { "the manifest has an unexpected path: $path" }
            return PublishedFile(path, part("bytes").jsonPrimitive.int, text("sha256"))
        }

        private fun JsonObject.part(name: String): JsonElement =
            get(name) ?: throw UnusableLaunchSitesException("\"$name\" is missing")

        private fun JsonObject.text(name: String): String = part(name).jsonPrimitive.content

        private fun JsonObject.number(name: String): Double = part(name).jsonPrimitive.double

        private fun ensure(condition: Boolean, message: () -> String) {
            if (!condition) throw UnusableLaunchSitesException(message())
        }

        /** The parser and its casts throw an [IllegalArgumentException] for a file of another form. */
        private fun <T> readable(block: () -> T): T = try {
            block()
        } catch (error: IllegalArgumentException) {
            throw UnusableLaunchSitesException("a file is not readable: ${error.message?.take(200)}", error)
        }
    }
}

private fun sha256(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
