package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import io.ktor.utils.io.ByteChannel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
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
    fun anOversizedBodyFailsOverToTheOtherHost() = runTest {
        val download = downloader { request ->
            requests += request.url.host
            if (request.url.host == "primary.test") {
                respond(ByteArray(OVERSIZED_BYTES))
            } else {
                respond(CONTENTS)
            }
        }

        assertEquals(CONTENTS, download.loadFile(PATH, PATTERN, CONTENTS).decodeToString())
        assertEquals(listOf("primary.test", "mirror.test"), requests)
    }

    @Test
    fun onlyManifestFilesAndTheAttemptAfterAMismatchRevalidate() = runTest {
        val revalidated = mutableListOf<Pair<String, Boolean>>()
        val download = downloader { request ->
            val path = request.url.encodedPath
            revalidated += path to request.headers.contains(REVALIDATE)
            when {
                path.endsWith("manifest.json") -> respond(
                    """{"schemaVersion":2,"set":"combined-by-sa","generatedAt":"2026-12-29T00:00:00Z",
                    "launches":{"tiles":[{"path":"launches/1/1.json","sha256":"tile",
                    "south":0,"west":0,"north":2,"east":2}]}}""",
                )
                path.endsWith(".sig") -> respond(ByteArray(SIGNATURE_BYTES))
                request.url.host == "primary.test" -> respond("old tile")
                else -> respond(CONTENTS)
            }
        }

        download.loadManifest {
            download.fromAvailableAddress { attempt ->
                attempt.readManifest(attempt.get("manifest.json").snapshotBytes(), Json)
            }
        }
        download.loadFile(PATH, PATTERN, CONTENTS)
        assertEquals(
            listOf("/manifest.json" to true, "/manifest.json.sig" to true, "/$PATH" to false, "/$PATH" to true),
            revalidated,
        )
    }

    private fun TestScope.downloader(
        nowMillis: () -> Long = { currentTime },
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
            sha256 = { it.decodeToString() },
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
        const val OVERSIZED_BYTES = 10_000_001
        const val SIGNATURE_BYTES = 64
        val PATTERN = LaunchSiteSnapshotTile.PATH_PATTERN
    }
}
