package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LaunchSiteSnapshotDownloadTest {
    private val requests = mutableListOf<String>()

    @Test
    fun aStalledBodyTimesOutAndTheLastHostCanTakeMoreThanTwentySeconds() = runTest {
        val startTimes = mutableListOf<Long>()
        val download = downloader {
            startTimes += currentTime
            if (startTimes.size == 1) {
                respond(ByteChannel())
            } else {
                delay(SLOW_REQUEST_MILLIS)
                respond(CONTENTS)
            }
        }

        assertEquals(CONTENTS, download.loadFile(PATH, PATTERN, CONTENTS).decodeToString())
        assertEquals(listOf(0L, FIRST_TIMEOUT_MILLIS), startTimes)
        assertEquals(FIRST_TIMEOUT_MILLIS + SLOW_REQUEST_MILLIS, currentTime)
    }

    @Test
    fun callerTimeoutIsPropagatedAndDoesNotTryTheMirror() = runTest {
        val download = downloader { request ->
            requests += request.url.host
            respond(ByteChannel())
        }

        assertFailsWith<TimeoutCancellationException> {
            withTimeout(CALLER_TIMEOUT_MILLIS) { download.loadFile(PATH, PATTERN, CONTENTS) }
        }
        assertEquals(listOf("primary.test"), requests)
    }

    @Test
    fun primaryIsTriedAgainAfterTenMinutes() = runTest {
        var clock = 0L
        var unavailable = true
        val download = downloader(nowMillis = { clock }) { request ->
            requests += request.url.host
            if (unavailable && request.url.host == "primary.test") {
                respond("", HttpStatusCode.ServiceUnavailable)
            } else {
                respond(CONTENTS)
            }
        }

        download.loadFile(PATH, PATTERN, CONTENTS)
        unavailable = false
        clock = MIRROR_PREFERENCE_MILLIS - 1
        download.loadFile(PATH, PATTERN, CONTENTS)
        clock++
        download.loadFile(PATH, PATTERN, CONTENTS)
        assertEquals(listOf("primary.test", "mirror.test", "mirror.test", "primary.test"), requests)
    }

    @Test
    fun overlappingFailuresDoNotExtendTheMirrorPreference() = runTest {
        var clock = START_MILLIS
        var unavailable = true
        val firstOnMirror = CompletableDeferred<Unit>()
        val finishFirst = CompletableDeferred<Unit>()
        val download = downloader(nowMillis = { clock }) { request ->
            val host = request.url.host
            requests += host
            when {
                unavailable && host == "primary.test" -> respond("", HttpStatusCode.ServiceUnavailable)
                host == "mirror.test" && requests.count { it == host } == 1 -> {
                    firstOnMirror.complete(Unit)
                    finishFirst.await()
                    respond(CONTENTS)
                }
                else -> respond(CONTENTS)
            }
        }

        val first = async { download.loadFile(PATH, PATTERN, CONTENTS) }
        firstOnMirror.await()
        download.loadFile(PATH, PATTERN, CONTENTS)
        unavailable = false
        clock += MIRROR_PREFERENCE_MILLIS / 2
        finishFirst.complete(Unit)
        first.await()

        clock = START_MILLIS + MIRROR_PREFERENCE_MILLIS
        download.loadFile(PATH, PATTERN, CONTENTS)
        assertEquals(listOf("primary.test", "mirror.test", "primary.test", "mirror.test", "primary.test"), requests)
    }

    @Test
    fun aHangingRefreshLeavesTheCurrentManifestAndTilesAvailable() = runTest {
        var clock = START_MILLIS
        var tile = "old tile"
        var hang = false
        val refreshStarted = CompletableDeferred<Unit>()
        val finishRefresh = CompletableDeferred<Unit>()
        val download = downloader(nowMillis = { clock }) { request ->
            when (request.url.encodedPath) {
                "/manifest.json" -> {
                    if (hang) {
                        refreshStarted.complete(Unit)
                        finishRefresh.await()
                    }
                    respond(MANIFEST)
                }
                "/manifest.json.sig" -> respond(ByteArray(SIGNATURE_BYTES))
                else -> respond(tile)
            }
        }

        val manifest = download.fetchTestManifest()
        assertFailsWith<IllegalArgumentException> { download.loadFile(PATH, PATTERN, CONTENTS) }
        clock += MANIFEST_REFRESH_MILLIS
        hang = true
        tile = CONTENTS
        val refresh = async { download.fetchTestManifest() }
        refreshStarted.await()

        try {
            withTimeout(CALLER_TIMEOUT_MILLIS) {
                assertTrue(download.isManifestCurrent(manifest))
            }
            withTimeout(CALLER_TIMEOUT_MILLIS) {
                assertEquals(CONTENTS, download.loadFile(PATH, PATTERN, CONTENTS).decodeToString())
            }
            withTimeout(CALLER_TIMEOUT_MILLIS) {
                assertSame(manifest, download.fetchTestManifest())
            }
        } finally {
            finishRefresh.complete(Unit)
        }
        assertSame(manifest, refresh.await())
    }

    @Test
    fun theBodyLimitAcceptsExactlyTenMegabytesAndRejectsOneMoreByte() = runTest {
        var primarySize = MAX_BODY_BYTES
        val download = downloader(sha256 = { CONTENTS }) { request ->
            requests += request.url.host
            if (request.url.host == "primary.test") respond(ByteArray(primarySize)) else respond(CONTENTS)
        }

        assertEquals(MAX_BODY_BYTES, download.loadFile(PATH, PATTERN, CONTENTS).size)
        assertEquals(listOf("primary.test"), requests)

        primarySize++
        assertEquals(CONTENTS.length, download.loadFile(PATH, PATTERN, CONTENTS).size)
        assertEquals(listOf("primary.test", "primary.test", "mirror.test"), requests)
    }

    @Test
    fun theFirstRefreshWaitsFiveMinutesFromTheManifestRequest() = runTest {
        checkRefreshWindow(afterFailure = false)
    }

    @Test
    fun aFailedRefreshStartsAnotherFiveMinuteWindow() = runTest {
        checkRefreshWindow(afterFailure = true)
    }

    private suspend fun TestScope.checkRefreshWindow(afterFailure: Boolean) {
        var clock = START_MILLIS
        var manifestRequests = 0
        var manifestUnavailable = false
        val download = downloader(nowMillis = { clock }) { request ->
            when (request.url.encodedPath) {
                "/manifest.json" -> {
                    manifestRequests++
                    if (manifestUnavailable) respond("", HttpStatusCode.ServiceUnavailable) else respond(MANIFEST)
                }
                "/manifest.json.sig" -> respond(ByteArray(SIGNATURE_BYTES))
                else -> respond("old tile")
            }
        }
        val manifest = download.fetchTestManifest()
        assertFailsWith<IllegalArgumentException> { download.loadFile(PATH, PATTERN, CONTENTS) }

        if (afterFailure) {
            clock += MANIFEST_REFRESH_MILLIS
            manifestUnavailable = true
            assertSame(manifest, download.fetchTestManifest())
            assertEquals(3, manifestRequests)
            manifestUnavailable = false
        }
        val previousRequests = manifestRequests

        clock += MANIFEST_REFRESH_MILLIS - 1
        assertSame(manifest, download.fetchTestManifest())
        assertEquals(previousRequests, manifestRequests, "no request before five minutes")
        clock++
        assertSame(manifest, download.fetchTestManifest())
        assertEquals(previousRequests + 1, manifestRequests, "one request at five minutes")
    }

    @Test
    fun onlyManifestFilesAndTheAttemptAfterAMismatchRevalidate() = runTest {
        val revalidated = mutableListOf<Pair<String, Boolean>>()
        val download = downloader { request ->
            val path = request.url.encodedPath
            revalidated += path to request.headers.contains(REVALIDATE)
            when {
                path.endsWith("manifest.json") -> respond(MANIFEST)
                path.endsWith(".sig") -> respond(ByteArray(SIGNATURE_BYTES))
                request.url.host == "primary.test" -> respond("old tile")
                else -> respond(CONTENTS)
            }
        }

        download.fetchTestManifest()
        download.loadFile(PATH, PATTERN, CONTENTS)
        assertEquals(
            listOf("/manifest.json" to true, "/manifest.json.sig" to true, "/$PATH" to false, "/$PATH" to true),
            revalidated,
        )
    }

    private suspend fun LaunchSiteSnapshotDownload.fetchTestManifest() = loadManifest {
        fromAvailableAddress { attempt ->
            attempt.readManifest(attempt.get("manifest.json").snapshotBytes(), Json)
        }
    }

    private fun TestScope.downloader(
        nowMillis: () -> Long = { currentTime },
        sha256: suspend (ByteArray) -> String = { it.decodeToString() },
        handle: MockRequestHandler,
    ): LaunchSiteSnapshotDownload {
        val engine = MockEngine(MockEngineConfig().apply {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler(handle)
        })
        return LaunchSiteSnapshotDownload(
            createCloudbaseHttpClient(engine, Json),
            listOf("https://primary.test/", "https://mirror.test/"),
            verifier = { _, _, _ -> true },
            sha256 = sha256,
            nowMillis = nowMillis,
            revalidate = { header(REVALIDATE, "true") },
        )
    }

    private companion object {
        const val PATH = "launches/1/1.json"
        const val CONTENTS = "tile"
        const val REVALIDATE = "Test-Revalidate"
        const val FIRST_TIMEOUT_MILLIS = 20_000L
        const val SLOW_REQUEST_MILLIS = 25_000L
        const val CALLER_TIMEOUT_MILLIS = 1_000L
        const val MIRROR_PREFERENCE_MILLIS = 600_000L
        const val MAX_BODY_BYTES = 10_000_000
        const val START_MILLIS = 900_000L
        const val MANIFEST_REFRESH_MILLIS = 300_000L
        const val MANIFEST = """{"schemaVersion":2,"set":"combined-by-sa","generatedAt":"2026-12-29T00:00:00Z",
            "launches":{"tiles":[{"path":"launches/1/1.json","sha256":"tile",
            "south":0,"west":0,"north":2,"east":2}]}}"""
        const val SIGNATURE_BYTES = 64
        val PATTERN = LaunchSiteSnapshotTile.PATH_PATTERN
    }
}
