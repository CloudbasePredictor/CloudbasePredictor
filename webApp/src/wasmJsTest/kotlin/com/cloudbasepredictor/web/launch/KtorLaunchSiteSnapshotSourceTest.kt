package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.launch.LaunchSiteNameIndexFile
import com.cloudbasepredictor.data.launch.StaticLaunchSiteRepository
import com.cloudbasepredictor.data.remote.createCloudbaseHttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class KtorLaunchSiteSnapshotSourceTest {
    private val requests = mutableListOf<String>()
    private val engine = MockEngine { request ->
        requests += request.url.encodedPath
        when (request.url.encodedPath) {
            "/app/data/launch-sites/manifest.json" -> respond(
                MANIFEST,
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
            "/app/data/launch-sites/names.tsv" -> respond(
                NAMES,
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "text/tab-separated-values"),
            )
            else -> respond("", HttpStatusCode.NotFound)
        }
    }
    private val source = KtorLaunchSiteSnapshotSource(
        httpClient = createCloudbaseHttpClient(engine, Json { ignoreUnknownKeys = true }),
        baseUrl = "https://site.test/app/data/launch-sites",
    )

    @Test
    fun theNameIndexIsFetchedOnFirstSearchOnly() = runTest {
        val repository = StaticLaunchSiteRepository(source)
        assertEquals(emptyList(), requests, "nothing is fetched before a search")

        val index = repository.getNameIndex()
        repository.getNameIndex()

        assertEquals(listOf("Säntis"), index?.entries?.map { it.name }, "UTF-8 text")
        assertEquals(listOf("/app/data/launch-sites/manifest.json", "/app/data/launch-sites/names.tsv"), requests)
    }

    @Test
    fun aPathOutsideTheSnapshotIsRefused() = runTest {
        assertFailsWith<IllegalArgumentException> {
            source.loadNameIndex(LaunchSiteNameIndexFile(path = "../secrets.tsv"))
        }
        assertEquals(emptyList(), requests)
    }

    private companion object {
        const val MANIFEST = """{"schemaVersion":1,"nameIndex":{"path":"names.tsv"},"tiles":[]}"""
        val NAMES = "#${LaunchSiteNameIndex.FORMAT}\t1\n#source\tParaglidingEarth\n#license\tCC BY-SA 3.0\n" +
            "5\t47.25\t9.34\tch\tSäntis\n"
    }
}
