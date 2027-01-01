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
                "/v2/translations/it/index.json",
                "/v2/combined/launches/67/92.json",
                "/v2/translations/en/ffvl/sample.json",
            ),
            requests,
        )
    }

    @Test
    fun reportsAnInvalidSignatureAndADamagedTranslationFileAsFailures() = runTest {
        val invalid = check(fault = Fault.Signature)
        val damaged = check(translation = """{"lang":"en","translations":42,"outdatedTranslations":[]}""")
        assertEquals("failure", invalid.status)
        assertTrue("signature" in invalid.details)
        assertEquals("failure", damaged.status)
        assertTrue("translation document" in damaged.details)
        for (bad in listOf("""{"text-id":{"text":"English text"}}""", "42")) {
            val unusable = check(
                translation = """{"lang":"en","translations":$bad,
                    "outdatedTranslations":{"text-id":{"text":"Earlier","by":"person"}}}""",
            )
            assertEquals("failure", unusable.status)
            assertTrue("No usable translations" in unusable.details)
        }
    }

    @Test
    fun acceptsTheFirstEnglishFileWithOnlyEarlierOrEmptyTranslations() = runTest {
        for (contents in listOf(
            """{"lang":"en","outdatedTranslations":{}}""",
            """{"lang":"en","machineTranslations":{},
                "outdatedTranslations":{"text-id":{"text":"Earlier","by":"person"}}}""",
            """{"lang":"en","translations":{}}""",
        )) {
            val verdict = check(translation = contents)
            assertEquals("success", verdict.status, verdict.details)
        }
    }

    @Test
    fun aTemporaryErrorLeavesTheAlertAlone() = runTest {
        val verdict = check(fault = Fault.Unavailable)
        assertEquals("unreachable", verdict.status)
    }

    @Test
    fun aPublicationMismatchIsRetriedOnceAfterASingleWait() = runTest {
        val calls = mutableListOf<String>()
        var waits = 0
        val verdicts = checkLaunchSitesWithRetry(listOf("first", "healthy", "second"), wait = { waits++ }) { address ->
            calls += address
            check(fault = Fault.IndexMismatch.takeIf { address != "healthy" && waits == 0 })
        }

        assertEquals(listOf("success", "success", "success"), verdicts.map { it.status })
        assertEquals(1, waits)
        assertEquals(listOf("first", "healthy", "second", "first", "second"), calls)
    }

    @Test
    fun invalidUtf8InATranslationFileIsAFormatFailure() = runTest {
        val verdict = check(fault = Fault.InvalidUtf8)
        assertEquals("failure", verdict.status, verdict.details)
        assertTrue("UTF-8" in verdict.details)
    }

    @Test
    fun rejectsAnInvalidEntryEvenWhenEnglishIsUsable() = runTest {
        val verdict = check(fault = Fault.InvalidEntry)
        assertEquals("failure", verdict.status, verdict.details)
        assertTrue("translation entry" in verdict.details)
    }

    private suspend fun check(
        requests: MutableList<String> = mutableListOf(),
        fault: Fault? = null,
        translation: String = """{"lang":"en","translations":{"text-id":"English text"}}""",
    ): LaunchSitesVerdict {
        val translationBytes = translationBytes(translation, fault)
        val index = """{"lang":"en","files":[{"source":"ffvl","path":"ffvl/sample.json",
            "sha256":"${hash(translationBytes)}"}]}"""
        val italianPath = if (fault == Fault.InvalidEntry) "invalid.json" else "../translations/it/index.json"
        val italian = """{"lang":"it","files":[]}"""
        val manifest = """{"schemaVersion":2,"set":"combined-by-sa","generatedAt":"2026-02-01T00:00:00Z",
            "sources":[{"key":"ffvl"}],"translations":[{"lang":"en","index":{"path":"../translations/en/index.json",
            "sha256":"${hash(index)}"}},{"lang":"it","index":{"path":"$italianPath",
            "sha256":"${hash(italian)}"}}],"launches":{"names":{"path":"launches/names.tsv","sha256":"${hash(NAMES)}"},
            "tiles":[{"path":"launches/67/92.json","sha256":"${hash(TILE)}",
            "north":46,"south":44,"east":6,"west":4}]}}"""
        val engine = MockEngine {
            val path = it.url.encodedPath
            requests += path
            if (fault == Fault.Unavailable) respond("", HttpStatusCode.ServiceUnavailable) else when (path) {
                "/v2/combined/manifest.json" -> respond(manifest)
                "/v2/combined/manifest.json.sig" -> respond(ByteArray(64))
                "/v2/combined/launches/names.tsv" -> respond(NAMES)
                "/v2/combined/launches/67/92.json" -> respond(TILE)
                "/v2/translations/en/index.json" -> respond(if (fault == Fault.IndexMismatch) "{}" else index)
                "/v2/translations/it/index.json" -> respond(italian)
                "/v2/translations/en/ffvl/sample.json" -> respond(translationBytes)
                else -> respond("", HttpStatusCode.NotFound)
            }
        }
        return createCloudbaseHttpClient(engine, Json).use { client ->
            checkLaunchSites(client, "https://launch-sites.test/v2/combined/") { _, bytes, _ ->
                fault != Fault.Signature && bytes.decodeToString() == manifest
            }
        }
    }

    private fun translationBytes(translation: String, fault: Fault?): ByteArray =
        translation.encodeToByteArray().also {
            if (fault == Fault.InvalidUtf8) it[it.indexOf('E'.code.toByte())] = 0xFF.toByte()
        }

    private enum class Fault { Signature, Unavailable, InvalidUtf8, IndexMismatch, InvalidEntry }

    private companion object {
        const val NAMES = "#launch-site-names\t1\n#source\tLaunches\n#license\tCC BY-SA 4.0\n1\t45\t5\tfr\tLaunch\n"
        const val TILE = """{"launches":[{"id":"ffvl:1","name":"Launch","lat":45,"lon":5,
            "texts":{"description":[{"id":"text-id","source":"ffvl","lang":"fr","text":"Original"}]}}]}"""

        fun hash(value: String): String = hash(value.encodeToByteArray())

        fun hash(value: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(value)
                .joinToString("") { "%02x".format(it) }
    }
}
