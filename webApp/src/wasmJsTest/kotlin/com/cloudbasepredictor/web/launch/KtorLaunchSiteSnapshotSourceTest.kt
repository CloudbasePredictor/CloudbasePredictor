package com.cloudbasepredictor.web.launch

import com.cloudbasepredictor.data.launch.LaunchSiteNameIndex
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotFile
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotManifest
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotSection
import com.cloudbasepredictor.data.launch.LaunchSiteSnapshotTile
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
    private var manifest = MANIFEST
    private var otherNames = OTHER_NAMES
    private var otherNamesFailure: Error? = null
    private val requests = mutableListOf<String>()
    private val engine = MockEngine { request ->
        requests += request.url.encodedPath
        if (request.url.encodedPath.endsWith("/other-names.tsv")) otherNamesFailure?.let { throw it }
        when (request.url.encodedPath) {
            "/v2/manifest.json" -> respond(
                manifest,
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "application/json"),
            )
            "/v2/launches/names.tsv", "/v2/launches/other-names.tsv" -> respond(
                if ("other" in request.url.encodedPath) otherNames else NAMES,
                HttpStatusCode.OK,
                headersOf(HttpHeaders.ContentType, "text/tab-separated-values"),
            )
            else -> respond("", HttpStatusCode.NotFound)
        }
    }
    private val source = KtorLaunchSiteSnapshotSource(
        httpClient = createCloudbaseHttpClient(engine, Json { ignoreUnknownKeys = true }),
        baseUrl = "https://site.test/v2",
    )

    @Test
    fun theNameIndexIsFetchedOnlyWhenAsked() = runTest {
        val repository = StaticLaunchSiteRepository(source)
        assertEquals(emptyList(), requests, "nothing is fetched before a search")

        val index = repository.getNameIndex()

        assertEquals(listOf("Säntis"), index?.entries?.map { it.name }, "UTF-8 text")
        assertEquals(listOf("/v2/manifest.json", "/v2/launches/names.tsv", "/v2/launches/other-names.tsv"), requests)
    }

    @Test
    fun aBrokenOtherNamesFileDoesNotHideThePrimaryNames() = runTest {
        otherNames = "Not an index"
        val index = StaticLaunchSiteRepository(source).getNameIndex()

        assertEquals(listOf("Säntis"), index?.entries?.map { it.name })
    }

    @Test
    fun aFailedBrowserFetchOfOtherNamesLeavesThePrimaryNames() = runTest {
        otherNamesFailure = Error("Fail to fetch")
        val index = StaticLaunchSiteRepository(source).getNameIndex()

        assertEquals(listOf("Säntis"), index?.entries?.map { it.name })
    }

    @Test
    fun aPathOutsideTheSnapshotIsRefused() = runTest {
        assertFailsWith<IllegalArgumentException> {
            source.loadNameIndex(
                LaunchSiteSnapshotManifest(
                    launches = LaunchSiteSnapshotSection(names = LaunchSiteSnapshotFile(path = "../secrets.tsv")),
                ),
            )
        }
        assertFailsWith<IllegalArgumentException> { source.loadTile(LaunchSiteSnapshotTile(path = "../1/1.json")) }
        assertEquals(emptyList(), requests)
    }

    @Test
    fun aManifestOfAnotherFormatIsRefused() = runTest {
        manifest = manifest.replace("\"schemaVersion\":2", "\"schemaVersion\":1")

        assertFailsWith<IllegalArgumentException> { source.loadManifest() }
    }

    private companion object {
        const val MANIFEST = """{"schemaVersion":2,"launches":{"names":{"path":"launches/names.tsv"},""" +
            """"otherNames":{"path":"launches/other-names.tsv"},"tiles":[{"path":"launches/1/1.json","sha256":"aa","south":46,"west":8,"north":48,"east":10}]}}"""
        const val OTHER_NAMES = "id\tname\n5\tAlp\n"
        val NAMES = "#${LaunchSiteNameIndex.FORMAT}\t1\n#source\tParaglidingEarth\n#license\tCC BY-SA 3.0\n" +
            "5\t47.25\t9.34\tch\tSäntis\n"
    }
}
