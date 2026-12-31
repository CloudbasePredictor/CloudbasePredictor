package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotDownload.Companion.MANIFEST_PATH
import com.cloudbasepredictor.data.remote.RemoteApiException
import com.cloudbasepredictor.data.remote.ciAlertOutputs
import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import com.cloudbasepredictor.model.needsEnglishTranslation
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.SignatureException
import java.security.spec.X509EncodedKeySpec
import kotlin.io.encoding.Base64
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.minutes

/** Samples each published address independently, with the same signature, hashes and parsers as the apps. */
fun main() {
    val verdicts = runBlocking {
        createCloudbaseHttpClient(OkHttp.create(), checkJson).use { client ->
            checkLaunchSitesWithRetry(PUBLISHED_LAUNCH_SITES_URLS) { checkLaunchSites(client, it) }
        }
    }
    verdicts.forEachIndexed { index, verdict ->
        println("Published launch sites, address ${index + 1}: ${verdict.status} (${verdict.details}).")
    }
    val status = when {
        verdicts.any { it.status == "failure" } -> "failure"
        verdicts.any { it.status == "unreachable" } -> "unreachable"
        else -> "success"
    }
    val details = verdicts.mapIndexed { index, verdict -> "- Address ${index + 1}: ${verdict.details}" }
        .joinToString("\n")
    System.getenv("GITHUB_OUTPUT")?.let {
        File(it).appendText(ciAlertOutputs("Published launch-site data does not fit the apps", status, details))
    }
    exitProcess(if (status == "failure") 1 else 0)
}

internal data class LaunchSitesVerdict(val status: String, val details: String)

internal suspend fun checkLaunchSitesWithRetry(
    addresses: List<String>,
    wait: suspend () -> Unit = { delay(PUBLICATION_SETTLE_TIME) },
    check: suspend (String) -> LaunchSitesVerdict,
): List<LaunchSitesVerdict> {
    val first = addresses.map { check(it) }
    if (first.all { it.status == "success" }) return first
    wait()
    return first.mapIndexed { index, verdict ->
        if (verdict.status == "success") verdict else check(addresses[index])
    }
}

internal suspend fun checkLaunchSites(
    client: HttpClient,
    address: String,
    verifier: LaunchSiteSignatureVerifier = { _, manifest, signature -> verifySignature(manifest, signature) },
): LaunchSitesVerdict {
    val download = LaunchSiteSnapshotDownload(
        client, listOf(address), verifier, ::checkSha256,
        revalidate = { header(HttpHeaders.CacheControl, "no-cache") },
    )
    return try {
        inspectLaunchSites(download)
        LaunchSitesVerdict("success", "Verified manifest, tiles, names and English translations")
    } catch (exception: RemoteApiException) {
        val status = if (exception.statusCode in TEMPORARY_HTTP_CODES || exception.statusCode >= SERVER_ERROR) {
            "unreachable"
        } else {
            "failure"
        }
        LaunchSitesVerdict(status, "Request returned HTTP ${exception.statusCode}")
    } catch (_: CharacterCodingException) {
        LaunchSitesVerdict("failure", "A translation document contains invalid UTF-8")
    } catch (_: IOException) {
        LaunchSitesVerdict("unreachable", "Could not reach the publication")
    } catch (_: SignatureException) {
        LaunchSitesVerdict("failure", "The launch-site manifest signature is invalid")
    } catch (exception: IllegalArgumentException) {
        LaunchSitesVerdict("failure", exception.message.orEmpty().lineSequence().first().take(MAX_DETAIL))
    }
}

private suspend fun inspectLaunchSites(download: LaunchSiteSnapshotDownload) {
    val manifest = download.fromAvailableAddress {
        it.readManifest(it.get(MANIFEST_PATH).snapshotBytes(), checkJson)
    }
    val names = requireNotNull(manifest.launches.names) { "No launch-site name index is listed" }
    val namesText = download.loadFile(names.path, LaunchSiteSnapshotFile.PATH_PATTERN, names.sha256).decodeToString()
    require(LaunchSiteNameIndex.parse(namesText).entries.isNotEmpty()) { "No usable launch-site names" }
    val english = requireNotNull(manifest.englishTranslationIndex) { "No usable English index is listed" }
    val indexBytes = download.loadFile(english.path, LAUNCH_TRANSLATION_PATH_PATTERN, english.sha256)
    val parts = parseEnglishTranslationIndex(indexBytes)
    val sources = manifest.sources.map { it.key }.toSet()
    val eligibleParts = parts.filter { it.source in sources }
    val areas = eligibleParts.map { it.area }.toSet()
    val tiles = manifest.launches.tiles
    val candidates = tiles.filter { it.translationArea in areas }
    val textTile = requireNotNull(candidates.firstOrNull { it.path == TEXT_TILE } ?: candidates.firstOrNull()) {
        "No English file matches a launch tile and source"
    }
    val sample = (listOf(textTile) + tiles.filter { it != textTile }.take(OTHER_TILES)).map { tile ->
        val bytes = download.loadFile(tile.path, LaunchSiteSnapshotTile.PATH_PATTERN, tile.sha256)
        checkJson.decodeFromString<LaunchSiteTileFile>(bytes.decodeToString()).launches.mapNotNull {
            it.toDomainModel(manifest.sources, tile.translationArea)
        }.also { require(it.isNotEmpty()) { "No usable launches in ${tile.path}" } }
    }
    val ids = sample.first().flatMap { site ->
        site.texts.filter { it.needsEnglishTranslation("en") }.mapNotNull { it.id }
    }.toSet()
    require(ids.isNotEmpty()) { "No launch text with an id in ${textTile.path}" }
    val areaParts = eligibleParts.filter { it.area == textTile.translationArea }
    val file = (areaParts.firstOrNull { it.source == TEXT_SOURCE } ?: areaParts.first()).file
    val fileBytes = download.loadFile(file.path, LAUNCH_TRANSLATION_PATH_PATTERN, file.sha256)
    val translations = parseEnglishTranslations(fileBytes)
    require(ids.any { it in translations }) { "No English translation for the sampled texts in ${file.path}" }
}

private val checkJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
}
private val publicKeys = KeyFactory.getInstance("Ed25519").let { factory ->
    LAUNCH_SITE_PUBLIC_KEYS.map { factory.generatePublic(X509EncodedKeySpec(Base64.decode(it))) }
}

private fun verifySignature(manifest: ByteArray, signature: ByteArray): Boolean =
    publicKeys.any { key ->
        Signature.getInstance("Ed25519").run {
            initVerify(key)
            update(manifest)
            verify(signature)
        }
    }

private fun checkSha256(data: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

// A publication can serve cached English indexes for ten minutes.
private val PUBLICATION_SETTLE_TIME = 11.minutes
private val TEMPORARY_HTTP_CODES = setOf(408, 429)
private const val SERVER_ERROR = 500
private const val MAX_DETAIL = 200
private const val OTHER_TILES = 2

// The tile around Saint-Hilaire has many French originals and translations.
private const val TEXT_TILE = "launches/67/92.json"
private const val TEXT_SOURCE = "ffvl"
