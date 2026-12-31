package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test
import java.security.MessageDigest
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LaunchSitesCheckTest {
    @Test
    fun acceptsTheSignedSnapshotThroughToAnEnglishTranslationOfASampledLaunch() = runTest {
        val requests = mutableListOf<String>()
        val verdict = check(requests = requests)
        assertEquals("success", verdict.status, verdict.details)
        assertEquals(
            listOf(
                "/v2/combined/manifest.json",
                "/v2/combined/manifest.json.sig",
                "/v2/combined/launches/names.tsv",
                "/v2/translations/en/index.json",
                "/v2/combined/launches/67/92.json",
                "/v2/translations/en/ffvl/area.json",
            ),
            requests,
        )
    }

    @Test
    fun reportsAnInvalidSignatureAndAnUnrelatedTranslationAsFailures() = runTest {
        val invalid = check(signed = false)
        val unrelated = check(translatedId = "different")
        assertEquals("failure", invalid.status)
        assertTrue("signature" in invalid.details)
        assertEquals("failure", unrelated.status)
        assertTrue("sampled texts" in unrelated.details)
    }

    @Test
    fun aTemporaryErrorLeavesTheAlertAlone() = runTest {
        val verdict = check(available = false)
        assertEquals("unreachable", verdict.status)
    }

    private suspend fun check(
        requests: MutableList<String> = mutableListOf(),
        signed: Boolean = true,
        translatedId: String = "text-id",
        available: Boolean = true,
    ): LaunchSitesVerdict {
        val translation = """{"lang":"en","translations":{"$translatedId":"English text"}}"""
        val index = """{"lang":"en","files":[{"source":"ffvl","area":"area","path":"ffvl/area.json",
            "sha256":"${hash(translation)}"}]}"""
        val manifest = """{"schemaVersion":2,"set":"combined-by-sa","generatedAt":"2026-02-01T00:00:00Z",
            "sources":[{"key":"ffvl"}],"translations":[{"lang":"en","index":{"path":"../translations/en/index.json",
            "sha256":"${hash(index)}"}}],"launches":{"names":{"path":"launches/names.tsv","sha256":"${hash(NAMES)}"},
            "tiles":[{"path":"launches/67/92.json","sha256":"${hash(TILE)}","area":"area",
            "north":46,"south":44,"east":6,"west":4}]}}"""
        val engine = MockEngine {
            val path = it.url.encodedPath
            requests += path
            if (!available) respond("", HttpStatusCode.ServiceUnavailable) else when (path) {
                "/v2/combined/manifest.json" -> respond(manifest)
                "/v2/combined/manifest.json.sig" -> respond(ByteArray(64))
                "/v2/combined/launches/names.tsv" -> respond(NAMES)
                "/v2/combined/launches/67/92.json" -> respond(TILE)
                "/v2/translations/en/index.json" -> respond(index)
                "/v2/translations/en/ffvl/area.json" -> respond(translation)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        return createCloudbaseHttpClient(engine, Json).use { client ->
            checkLaunchSites(client, "https://launch-sites.test/v2/combined/") { _, bytes, _ ->
                signed && bytes.decodeToString() == manifest
            }
        }
    }

    private companion object {
        const val NAMES = "#launch-site-names\t1\n#source\tLaunches\n#license\tCC BY-SA 4.0\n1\t45\t5\tfr\tLaunch\n"
        const val TILE = """{"launches":[{"id":"ffvl:1","name":"Launch","lat":45,"lon":5,
            "texts":{"description":[{"id":"text-id","source":"ffvl","lang":"fr","text":"Original"}]}}]}"""

        fun hash(value: String): String =
            MessageDigest.getInstance("SHA-256").digest(value.encodeToByteArray())
                .joinToString("") { "%02x".format(it) }
    }
}
