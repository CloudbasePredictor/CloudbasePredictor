package com.cloudbasepredictor.buildlogic.launchsites

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.util.zip.GZIPInputStream

/** No address has usable launch sites; the message names the reason of each. */
class LaunchSitesUnavailableException(message: String) : Exception(message)

/**
 * Downloads the launch sites that ship in the APK from the first of [addresses] that has a complete and correct set.
 * The files of a set come from one address in one attempt. Each address gets [ATTEMPTS] of them when a new one can
 * help: after a failure of the network or the server, or when the files do not belong to the manifest, which happens
 * when new data is published in between.
 */
class LaunchSitesDownload(
    private val addresses: List<String>,
    private val minLaunches: Int = MIN_LAUNCHES,
    private val pauseMillis: Long = 3_000,
) {
    fun load(): BundledLaunchSites {
        val reasons = addresses.map { address ->
            try {
                return loadFrom(if (address.endsWith("/")) address else "$address/")
            } catch (error: IOException) {
                "$address: ${error.message ?: error}"
            } catch (error: UnusableLaunchSitesException) {
                "$address: ${error.message}"
            }
        }
        throw LaunchSitesUnavailableException(reasons.joinToString("; "))
    }

    private fun loadFrom(address: String): BundledLaunchSites {
        repeat(ATTEMPTS - 1) {
            try {
                return loadOnce(address)
            } catch (error: HttpStatusException) {
                if (!error.isTemporary) throw error
            } catch (_: IOException) {
                // Tried again below.
            }
            Thread.sleep(pauseMillis)
        }
        return loadOnce(address)
    }

    private fun loadOnce(address: String): BundledLaunchSites {
        val published = PublishedLaunchSites.parse(get(address + PublishedLaunchSites.MANIFEST_PATH, MAX_MANIFEST_BYTES))
        val (names, otherNames, geoJson) = listOf(published.names, published.otherNames, published.geoJson).map { file ->
            if (file.bytes > MAX_FILE_BYTES) throw UnusableLaunchSitesException("${file.path} has ${file.bytes} bytes")
            get(address + file.path, file.bytes).also {
                if (!file.isIn(it)) throw IOException("${file.path} is not the file that the manifest lists")
            }
        }
        return published.bundle(geoJson, names, otherNames, minLaunches)
    }

    private fun get(url: String, maxBytes: Int): ByteArray {
        val deadline = System.nanoTime() + REQUEST_NANOS
        val connection = URI(url).toURL().openConnection() as? HttpURLConnection
            ?: throw UnusableLaunchSitesException("not an address of a web server")
        connection.connectTimeout = CONNECT_MILLIS
        connection.readTimeout = READ_MILLIS
        connection.useCaches = false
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
        const val ATTEMPTS = 2

        /** The database has about 12,000 launches; far fewer are a truncated set. */
        const val MIN_LAUNCHES = 8_000
        private const val CONNECT_MILLIS = 10_000
        private const val READ_MILLIS = 20_000
        private const val REQUEST_NANOS = 120_000_000_000L
        private const val MAX_MANIFEST_BYTES = 5_000_000
        private const val MAX_FILE_BYTES = 50_000_000
        private const val BUFFER_BYTES = 65_536
        private const val HTTP_TOO_MANY_REQUESTS = 429
    }
}
