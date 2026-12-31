package com.cloudbasepredictor.buildlogic.launchsites

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.KeyFactory
import java.security.Signature
import java.security.SignatureException
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.zip.GZIPInputStream

/** No address has usable launch sites; the message names the reason of each. */
class LaunchSitesUnavailableException(message: String) : Exception(message)

/**
 * Downloads the launch sites that ship in the APK from the first of [addresses] that has a complete and correct set.
 * The manifest, its signature and the data files come from one address in each attempt.
 * A temporary failure or a publication between requests allows a second attempt after a pause.
 */
class LaunchSitesDownload(
    private val addresses: List<String>,
    private val minLaunches: Int = MIN_LAUNCHES,
    spkiKeys: List<String> = PUBLIC_KEYS,
    private val pauseMillis: Long = 3_000,
) {
    private val keys = spkiKeys.map {
        KeyFactory.getInstance("Ed25519").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(it)))
    }

    fun load(requireTranslations: Boolean = true, warn: (String) -> Unit = {}): BundledLaunchSites {
        var verifiedLaunches: BundledLaunchSites? = null
        val reasons = addresses.map { address ->
            try {
                return loadFrom(address.trimEnd('/') + "/") { if (verifiedLaunches == null) verifiedLaunches = it }
            } catch (error: IOException) {
                "$address: ${error.message ?: error}"
            } catch (error: UnusableLaunchSitesException) {
                "$address: ${error.message}"
            }
        }
        val reason = reasons.joinToString("; ")
        if (!requireTranslations) verifiedLaunches?.let {
            warn("The APK gets the launch sites without English translations. $reason")
            return it
        }
        throw LaunchSitesUnavailableException(reason)
    }

    private fun loadFrom(address: String, onVerified: (BundledLaunchSites) -> Unit): BundledLaunchSites {
        try {
            return loadOnce(address, onVerified)
        } catch (error: HttpStatusException) {
            if (!error.isTemporary) throw error
        } catch (_: IOException) {
            // Retry the whole set, including the manifest and its signature.
        }
        Thread.sleep(pauseMillis)
        return loadOnce(address, onVerified)
    }

    private fun loadOnce(address: String, onVerified: (BundledLaunchSites) -> Unit): BundledLaunchSites {
        val manifest = get(address + PublishedLaunchSites.MANIFEST_PATH, MAX_MANIFEST_BYTES)
        val signature = get(address + MANIFEST_SIGNATURE_PATH, SIGNATURE_BYTES)
        val verified = signature.size == SIGNATURE_BYTES && keys.any { key ->
            Signature.getInstance("Ed25519").run {
                initVerify(key)
                update(manifest)
                try {
                    verify(signature)
                } catch (_: SignatureException) {
                    false
                }
            }
        }
        if (!verified) throw IOException("the manifest signature is invalid")
        val published = PublishedLaunchSites.parse(manifest)
        val (names, otherNames, geoJson) = listOf(published.names, published.otherNames, published.geoJson)
            .map { getPublished(address, it) }
        val bundle = published.bundle(geoJson, names, otherNames, minLaunches).also(onVerified)
        val index = published.englishIndex() ?: return bundle
        val english = getPublished(address, index)
        val files = published.englishFiles(english).associate {
            "translations/en/${it.path}" to getPublished(URI(address).resolve(index.path).toString(), it)
        }
        return BundledLaunchSites(bundle.files + files + ("translations/en/index.json" to english), bundle.differentTiles)
    }

    private fun getPublished(address: String, file: PublishedFile): ByteArray {
        if (file.bytes !in 0..MAX_FILE_BYTES) throw UnusableLaunchSitesException("${file.path} has ${file.bytes} bytes")
        return get(URI(address).resolve(file.path).toString(), file.bytes).also {
            if (!file.isIn(it)) throw IOException("${file.path} is not the file that the manifest lists")
        }
    }

    private fun get(url: String, maxBytes: Int): ByteArray {
        val deadline = System.nanoTime() + REQUEST_NANOS
        val connection = URI(url).toURL().openConnection() as? HttpURLConnection
            ?: throw UnusableLaunchSitesException("not an address of a web server")
        connection.connectTimeout = CONNECT_MILLIS
        connection.readTimeout = READ_MILLIS
        connection.useCaches = false
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("User-Agent", "Gradle")
        connection.setRequestProperty("Accept-Encoding", "gzip")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw HttpStatusException(connection.responseCode, url)
            }
            val body = connection.inputStream
            val content = if (connection.contentEncoding == "gzip") GZIPInputStream(body) else body
            val result = ByteArrayOutputStream()
            val buffer = ByteArray(BUFFER_BYTES)
            while (true) {
                val count = content.read(buffer)
                if (count < 0) return result.toByteArray()
                result.write(buffer, 0, count)
                if (result.size() > maxBytes) throw IOException("$url has more than the expected $maxBytes bytes")
                if (System.nanoTime() > deadline) throw IOException("$url takes too long")
            }
        } finally {
            connection.disconnect()
        }
    }

    private class HttpStatusException(status: Int, url: String) : IOException("HTTP $status for $url") {
        val isTemporary = status == HTTP_TOO_MANY_REQUESTS || status == HttpURLConnection.HTTP_CLIENT_TIMEOUT ||
            status >= HttpURLConnection.HTTP_INTERNAL_ERROR
    }

    companion object {
        // SPKI public keys from the launch-sites repository, working key followed by spare.
        internal val PUBLIC_KEYS = listOf(
            "MCowBQYDK2VwAyEAO475iolHazDYUb6oIqd5yo4XnenKw2ZPzQdD1ADeDEs=",
            "MCowBQYDK2VwAyEAp3YMEB8K6hcoctFSjxZPMbMvrIrfx1NRFlyRk3/OuoA=",
        )
        private const val MANIFEST_SIGNATURE_PATH = "manifest.json.sig"
        private const val SIGNATURE_BYTES = 64

        /** The database has about 12,000 launches; far fewer are a truncated set. */
        const val MIN_LAUNCHES = 8_000
        private const val CONNECT_MILLIS = 10_000
        private const val READ_MILLIS = 20_000
        private const val REQUEST_NANOS = 120_000_000_000L
        private const val MAX_MANIFEST_BYTES = 5_000_000
        private const val MAX_FILE_BYTES = 50_000_000
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val BUFFER_BYTES = 65_536
    }
}
