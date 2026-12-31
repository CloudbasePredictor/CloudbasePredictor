package com.cloudbasepredictor.buildlogic

import com.cloudbasepredictor.buildlogic.launchsites.LaunchSitesDownload
import com.cloudbasepredictor.buildlogic.launchsites.LaunchSitesUnavailableException
import com.cloudbasepredictor.data.launch.LAUNCH_SITE_PUBLIC_KEYS
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64
import kotlin.concurrent.thread

/** The build gets the launch sites of the APK from the published files (buildSrc), or none of them. */
class LaunchSitesDownloadTest {
    private val first = FilesServer()
    private val second = FilesServer()

    @After
    fun tearDown() {
        first.close()
        second.close()
    }

    @Test
    fun theTilesAreBuiltByteForByteAndTheManifestHasOnlyWhatTheAppReads() {
        first.files = published()

        val launchSites = load()

        assertEquals(0, launchSites.differentTiles)
        val files = launchSites.files
        assertEquals(TILES.keys + setOf(NAMES, OTHER_NAMES, MANIFEST), files.keys)
        TILES.forEach { (path, text) -> assertEquals(text, files.getValue(path).decodeToString()) }
        assertEquals(NAMES_TEXT, files.getValue(NAMES).decodeToString())
        assertEquals(OTHER_NAMES_TEXT, files.getValue(OTHER_NAMES).decodeToString())
        assertEquals(
            published().getValue(MANIFEST).replace(DOWNLOADS, "").replace(LANDINGS, "") + "\n",
            files.getValue(MANIFEST).decodeToString(),
        )
        assertEquals("all from the first address", emptyList<String>(), second.requests)
    }

    @Test
    fun theSecondAddressIsAskedWhenTheFirstOneHasNoUsableSet() {
        second.files = published()
        val damaged = published() + (GEOJSON to GEOJSON_TEXT.replace("Alp", "Alb"))

        listOf(emptyMap(), damaged, published() + (MANIFEST to "<!DOCTYPE html>")).forEach { files ->
            first.files = files
            assertEquals(TILES.size + 3, load().files.size)
        }
        first.close()
        assertEquals("no connection", TILES.size + 3, load().files.size)
    }

    @Test
    fun anotherOrderOfFieldsAndRecordsGivesACompleteSetWithItsOwnHashes() {
        val geoJson = GEOJSON_TEXT.replace(
            """"name":"Alp","members":["pge:3"]""",
            """"members":["pge:3"],"country":"at","name":"Alp"""",
        )
        first.files = published { manifest ->
            manifest.replace(size(GEOJSON_TEXT), size(geoJson))
                .replace(sha256(TILES.values.first()), sha256("reordered"))
        } + (GEOJSON to geoJson)

        val launchSites = load()

        assertEquals("one with other fields first, one published otherwise", 2, launchSites.differentTiles)
        val manifest = launchSites.files.getValue(MANIFEST).decodeToString()
        TILES.keys.forEach { path ->
            val written = launchSites.files.getValue(path).decodeToString()
            assertTrue(path, size(written) in manifest.substringAfter(path).substringBefore('}'))
        }
        assertEquals(
            """{"launches":[{"id":"pge:3","name":"Alp","lat":48,"lon":7,"members":["pge:3"],"country":"at"}]}""" + "\n",
            launchSites.files.getValue("launches/69/93.json").decodeToString(),
        )
        assertEquals(emptyList<String>(), second.requests)
    }

    @Test
    fun duplicateNameIdsAreRefusedEvenWhenTheCountAndHashMatch() {
        val duplicate = NAMES_TEXT.replace("pge:9\t", "pge:10\t")
        first.files = published { it.replace(size(NAMES_TEXT), size(duplicate)) } + (NAMES to duplicate)

        val error = assertThrows(LaunchSitesUnavailableException::class.java) { load() }

        assertTrue(error.message, "the names have launch pge:10 twice" in error.message.orEmpty())
    }

    @Test
    fun aSetPublishedInBetweenIsLoadedAgainWithItsSignature() {
        first.files = published() + (GEOJSON to "{}")
        first.onRequest = {
            if (first.requests.count { it == MANIFEST } == 2) {
                val newDate = "2026-12-02"
                first.files = published(key = KEYS.last()) { it.replace("2026-12-01", newDate) }
            }
        }

        assertEquals(TILES.size + 3, load().files.size)
        assertEquals(2, first.requests.count { it == MANIFEST })
        assertEquals(2, first.requests.count { it == SIGNATURE })
        assertEquals(emptyList<String>(), second.requests)
    }

    @Test
    fun aPublicationBetweenManifestAndSignatureRetriesTheSameAddress() {
        val latestDate = "2026-12-02"
        val latest = published { it.replace("2026-12-01", latestDate) }
        first.files = published() + (SIGNATURE to latest.getValue(SIGNATURE))
        first.onRequest = {
            if (first.requests.count { it == MANIFEST } == 2) first.files = latest
        }

        val launchSites = load(addresses = listOf(first.address))

        assertTrue(latestDate in launchSites.files.getValue(MANIFEST).decodeToString())
        assertEquals(listOf(MANIFEST, SIGNATURE, MANIFEST, SIGNATURE), first.requests.take(4))
        assertEquals(emptyList<String>(), second.requests)
    }

    @Test
    fun aTemporaryServerFailureIsRetriedButAMissingFileIsAskedOnce() {
        first.failure = 503

        val error = assertThrows(LaunchSitesUnavailableException::class.java) { load() }

        assertEquals(listOf(MANIFEST, MANIFEST), first.requests)
        assertEquals(listOf(MANIFEST), second.requests)
        val message = error.message.orEmpty()
        assertTrue(message, "HTTP 503" in message && "HTTP 404" in message)
    }

    @Test
    fun aSetThatIsNotCompleteAndCorrectIsRefused() {
        val cases = mapOf(
            "HTTP 404" to published() - NAMES,
            "HTTP 404 for ${first.address}/$SIGNATURE" to published() - SIGNATURE,
            "signature is invalid" to published().let { it + (MANIFEST to it.getValue(MANIFEST) + "\n") },
            "unexpected set" to published { it.replace("combined-by-sa", "another-set") },
            "names.tsv is not the file" to published() + (NAMES to NAMES_TEXT.replace("Alp", "Alb")),
            "more than the expected" to published() + (NAMES to NAMES_TEXT + "more"),
            "launches.geojson is not the file" to published() + (GEOJSON to GEOJSON_TEXT.replace("Alp", "Alb")),
            "launches in launches/68/93.json, the manifest says 4" to
                published { it.replace("\"count\":3", "\"count\":4") },
            "has the format 3" to published { it.replace("\"schemaVersion\":2", "\"schemaVersion\":3") },
            "unexpected path: launches/../../secret.json" to
                published { it.replace(TILES.keys.first(), "launches/../../secret.json") },
            "generatedAt" to published { it.replace("T00:00:00.000Z", "") },
            "launches, the manifest says 6" to published { it.replace("\"count\":5", "\"count\":6") },
            "names, the manifest says 6" to published { it.replace("\"entryCount\":5", "\"entryCount\":6") },
            "unknown sources" to published { it.replace("\"key\":\"pge\"", "\"key\":\"abc\"") },
            "is in no tile" to published { it.replace("\"south\":46", "\"south\":47.4") },
            "\"sources\" is missing" to published { it.replace("\"sources\"", "\"origins\"") },
            "not readable" to published { "{" },
        )
        cases.forEach { (reason, files) ->
            first.files = files
            val error = assertThrows(reason, LaunchSitesUnavailableException::class.java) { load() }
            assertTrue("$reason: ${error.message}", reason in error.message.orEmpty())
        }
        first.files = published()
        val tooFew = assertThrows(LaunchSitesUnavailableException::class.java) { load(minLaunches = 6) }
        assertTrue(tooFew.message, "below the minimum of 6" in tooFew.message.orEmpty())
    }

    @Test
    fun theBuildAndTheAppsUseTheSamePublisherKeys() {
        assertEquals(LAUNCH_SITE_PUBLIC_KEYS, LaunchSitesDownload.PUBLIC_KEYS)
    }

    @Test
    fun packagesEnglishFromTheVerifiedIndexAndFallsBackForADamagedTranslation() {
        val part = """{"lang":"en","translations":{"id":"English"}}"""
        val index = """{"lang":"en","files":[{"source":"ffvl","path":"renamed/part.json",${size(part)}},
            {"source":"unlisted","path":"other/part.json",${size(part)}}]}"""
        val published = published { manifest ->
            manifest.dropLast(1) + ""","translations":[{"lang":"en","index":
                {"path":"../translations/en/index.json",${size(index)}}}]}"""
        } + mapOf("/translations/en/index.json" to index, "/translations/en/renamed/part.json" to part)
        first.files = published + ("/translations/en/renamed/part.json" to part.replace("English", "Damaged"))
        second.files = published

        val bundle = load()
        assertEquals(index, bundle.files.getValue("translations/en/index.json").decodeToString())
        assertEquals(part, bundle.files.getValue("translations/en/renamed/part.json").decodeToString())
        assertEquals(
            listOf("/translations/en/index.json", "/translations/en/renamed/part.json"),
            second.requests.filter { it.startsWith("/translations/") },
        )

        second.files = first.files
        val warnings = mutableListOf<String>()
        val fallback = downloader().load(requireTranslations = false, warn = warnings::add)
        assertEquals(TILES.keys + setOf(MANIFEST, NAMES, OTHER_NAMES), fallback.files.keys)
        assertTrue(warnings.single().contains("without English translations"))
        assertThrows(LaunchSitesUnavailableException::class.java) { downloader().load(requireTranslations = true) }

        first.files = published()
        assertEquals(TILES.keys + setOf(MANIFEST, NAMES, OTHER_NAMES), downloader().load().files.keys)
    }

    private fun load(minLaunches: Int = 5, addresses: List<String> = listOf(first.address, second.address)) =
        downloader(minLaunches, addresses).load()

    private fun downloader(minLaunches: Int = 5, addresses: List<String> = listOf(first.address, second.address)) =
        LaunchSitesDownload(
            addresses,
            minLaunches,
            spkiKeys = KEYS.map { Base64.getEncoder().encodeToString(it.public.encoded) },
            pauseMillis = 1,
        )

    /** Answers every request with the text of [files] at that path. */
    private class FilesServer : Closeable {
        @Volatile var files = emptyMap<String, String>()
        @Volatile var failure: Int? = null
        @Volatile var onRequest: () -> Unit = {}
        val requests: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
        private val socket = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        val address = "http://${socket.inetAddress.hostAddress}:${socket.localPort}/set"

        init {
            thread(isDaemon = true) {
                try {
                    while (true) socket.accept().use { client ->
                        val lines = client.getInputStream().bufferedReader()
                        val path = lines.readLine().orEmpty().split(' ').getOrNull(1).orEmpty().removePrefix("/set/")
                        while (!lines.readLine().isNullOrEmpty()) Unit
                        requests += path
                        onRequest()
                        val text = files[path].orEmpty()
                        val body = if (path == SIGNATURE) Base64.getDecoder().decode(text) else text.encodeToByteArray()
                        val status = failure ?: if (path in files) 200 else 404
                        val head = "HTTP/1.1 $status S\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n"
                        client.getOutputStream().write(head.encodeToByteArray() + body)
                    }
                } catch (_: SocketException) {
                    // Closed.
                }
            }
        }

        override fun close() = socket.close()
    }

    @Suppress("MaxLineLength") // The files as they are published.
    private companion object {
        const val MANIFEST = "manifest.json"
        const val SIGNATURE = "manifest.json.sig"
        val KEYS = List(2) { KeyPairGenerator.getInstance("Ed25519").generateKeyPair() }
        const val GEOJSON = "launches.geojson"
        const val NAMES = "launches/names.tsv"
        const val OTHER_NAMES = "launches/other-names.tsv"
        const val LANDINGS = ""","landings":{"count":0}"""

        const val NAMES_TEXT = "#launch-site-names\t1\n#source\tS\n#license\tL\n" +
            "pge:10\t46.5\t7\t\tAlp\npge:9\t46.5\t7\t\tAlp\nffvl:2\t46.5\t7\t\tAlp\npge:3\t48\t7\t\tAlp\npge:4\t90\t180\t\tAlp\n"
        const val OTHER_NAMES_TEXT = "id\tname\nffvl:2\tAlm\n"

        /** In another order than the tiles; numbers and texts must stay as they are written here. */
        val GEOJSON_TEXT = """
            {"type":"FeatureCollection","features":[
            {"type":"Feature","id":"pge:9","geometry":{"type":"Point","coordinates":[7.0,46.50]},"properties":{"name":"Süd \"1\"\n","altitude":1520.0,"members":["pge:9"]}},
            {"type":"Feature","id":"ffvl:2","geometry":{"type":"Point","coordinates":[7.25,46.5]},"properties":{"country":"fr","otherNames":[{"source":"ffvl","name":"Alm"}],"name":"Alp","members":["ffvl:2","pge:8"]}},
            {"type":"Feature","id":"pge:10","geometry":{"type":"Point","coordinates":[6,46]},"properties":{"name":"Alp","wind":{"N":2,"S":null},"members":["pge:10"]}},
            {"type":"Feature","id":"pge:3","geometry":{"type":"Point","coordinates":[7,48]},"properties":{"name":"Alp","members":["pge:3"]}},
            {"type":"Feature","id":"pge:4","geometry":{"type":"Point","coordinates":[180,90]},"properties":{"name":"Alp","members":["pge:4"]}}
            ]}
        """.trimIndent()

        val TILES = mapOf(
            "launches/68/93.json" to """{"launches":[""" +
                """{"id":"ffvl:2","name":"Alp","otherNames":[{"source":"ffvl","name":"Alm"}],"lat":46.5,"lon":7.25,"country":"fr","members":["ffvl:2","pge:8"]},""" +
                """{"id":"pge:10","name":"Alp","lat":46,"lon":6,"wind":{"N":2,"S":null},"members":["pge:10"]},""" +
                """{"id":"pge:9","name":"Süd \"1\"\n","lat":46.50,"lon":7.0,"altitude":1520.0,"members":["pge:9"]}]}""" + "\n",
            "launches/69/93.json" to
                """{"launches":[{"id":"pge:3","name":"Alp","lat":48,"lon":7,"members":["pge:3"]}]}""" + "\n",
            "launches/89/179.json" to
                """{"launches":[{"id":"pge:4","name":"Alp","lat":90,"lon":180,"members":["pge:4"]}]}""" + "\n",
        )
        val DOWNLOADS = """"ids":{"path":"launches/ids.tsv"},"geojson":{"path":"$GEOJSON",${size(GEOJSON_TEXT)}},"csv":{"path":"launches.csv"},"""

        /** The published files, with a manifest changed by [change]. */
        fun published(key: KeyPair = KEYS.first(), change: (String) -> String = { it }): Map<String, String> {
            val tiles = TILES.entries.joinToString(",") { (path, text) ->
                val (south, west) = path.removePrefix("launches/").removeSuffix(".json").split("/").map { it.toInt() * 2 }
                    .let { (row, column) -> row - 90 to column - 180 }
                """{"path":"$path","south":$south,"west":$west,"north":${south + 2},"east":${west + 2},"count":${text.split("\"lat\"").size - 1},${size(text)}}"""
            }
            val manifest = """{"schemaVersion":2,"set":"combined-by-sa","generatedAt":"2026-12-01T00:00:00.000Z","sources":[""" +
                """{"key":"pge","name":"S","attributionShort":"© S"},{"key":"ffvl","name":"F","attributionShort":"© F"}],""" +
                """"launches":{"count":5,$DOWNLOADS"names":{"path":"$NAMES","entryCount":5,${size(NAMES_TEXT)}},""" +
                """"otherNames":{"path":"$OTHER_NAMES",${size(OTHER_NAMES_TEXT)}},"tiles":[$tiles]}$LANDINGS}"""
            val signed = change(manifest)
            val signature = Signature.getInstance("Ed25519").run {
                initSign(key.private)
                update(signed.encodeToByteArray())
                sign()
            }
            return mapOf(
                MANIFEST to signed,
                SIGNATURE to Base64.getEncoder().encodeToString(signature),
                GEOJSON to GEOJSON_TEXT,
                NAMES to NAMES_TEXT,
                OTHER_NAMES to OTHER_NAMES_TEXT,
            )
        }

        fun size(text: String) = """"bytes":${text.encodeToByteArray().size},"sha256":"${sha256(text)}""""

        fun sha256(text: String): String = MessageDigest.getInstance("SHA-256")
            .digest(text.encodeToByteArray())
            .joinToString("") { "%02x".format(it) }
    }
}
