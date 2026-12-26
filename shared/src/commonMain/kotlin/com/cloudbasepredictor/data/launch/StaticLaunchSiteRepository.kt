package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.data.remote.ParaglidingEarthFeature
import com.cloudbasepredictor.data.remote.toDomainModel
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * [LaunchSiteRepository] backed by the published launch-site snapshot, shared by Android and web.
 * Loads the manifest once, then the tiles intersecting the requested [LaunchSiteBounds] in parallel,
 * converts the raw features with the shared [toDomainModel] rule, filters to the exact viewport, and
 * returns the closest results.
 *
 * All state is guarded so overlapping viewport requests do not fetch the same tile twice; a single
 * failing tile degrades to a partial result instead of failing the whole map.
 *
 * [getNameIndex] reads the snapshot's name index on first use only, for search by name.
 */
class StaticLaunchSiteRepository(
    private val source: LaunchSiteSnapshotSource,
    private val maxResults: Int = MAX_RESULTS,
    private val maxCachedTiles: Int = MAX_CACHED_TILES,
) : LaunchSiteRepository {
    private val manifestMutex = Mutex()
    private var cachedManifest: LaunchSiteSnapshotManifest? = null

    private val nameIndexMutex = Mutex()
    private var cachedNameIndex: LaunchSiteNameIndex? = null

    private val tileMutex = Mutex()
    private val cachedTiles = LinkedHashMap<String, List<ParaglidingLaunchSite>>()
    private val pendingTiles = HashMap<String, CompletableDeferred<List<ParaglidingLaunchSite>?>>()

    override suspend fun getLaunchSites(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite> {
        val manifest = loadManifestOnce()
        val tiles = manifest?.tiles.orEmpty().filter { bounds.intersects(it.bounds()) }
        if (tiles.isEmpty()) return emptyList()

        val loaded = coroutineScope {
            tiles.map { tile -> async { loadTileSites(tile) } }.awaitAll()
        }.flatten()
        return selectVisibleSites(bounds, loaded)
    }

    /**
     * The name index of the snapshot, loaded and parsed once: a copy the source holds locally first, else the
     * index the manifest names. Null while it cannot be read (no network on the web, no index anywhere, a damaged
     * file); the next call tries again. Concurrent calls share one load.
     */
    suspend fun getNameIndex(): LaunchSiteNameIndex? {
        cachedNameIndex?.let { return it }
        return nameIndexMutex.withLock {
            cachedNameIndex ?: loadNameIndex()?.also { cachedNameIndex = it }
        }
    }

    @Suppress("TooGenericExceptionCaught")
    private suspend fun loadNameIndex(): LaunchSiteNameIndex? {
        return try {
            source.loadLocalNameIndex() ?: source.loadNameIndex(loadManifestOnce()?.nameIndex)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Throwable) {
            if (error.isFatalRuntimeError()) throw error
            null
        }
    }

    private fun selectVisibleSites(
        bounds: LaunchSiteBounds,
        sites: List<ParaglidingLaunchSite>,
    ): List<ParaglidingLaunchSite> {
        return sites
            .distinctBy(ParaglidingLaunchSite::id)
            .filter { bounds.contains(it.latitude, it.longitude) }
            .sortedBy { squaredDistanceToCenter(bounds, it) }
            .take(maxResults)
            .sortedBy(ParaglidingLaunchSite::name)
    }

    private suspend fun loadManifestOnce(): LaunchSiteSnapshotManifest? {
        cachedManifest?.let { return it }
        return manifestMutex.withLock {
            cachedManifest ?: runCatching { source.loadManifest() }
                .onFailure { if (it.isFatalRuntimeError()) throw it }
                .getOrNull()
                ?.also { cachedManifest = it }
        }
    }

    // A pending load completes with null when its owner was cancelled (the map moved on) or hit a
    // fatal error; waiters then retry, so one cancelled viewport never leaves another viewport
    // without that tile. The exits are the cache hit, a waiter's shared result and the owner's own load.
    @Suppress("ReturnCount")
    private suspend fun loadTileSites(tile: LaunchSiteSnapshotTile): List<ParaglidingLaunchSite> {
        while (true) {
            val (deferred, owned) = tileMutex.withLock {
                cachedTiles[tile.path]?.let { cached -> return touchCache(tile.path, cached) }
                pendingTiles[tile.path]?.let { existing -> existing to false }
                    ?: CompletableDeferred<List<ParaglidingLaunchSite>?>()
                        .also { fresh -> pendingTiles[tile.path] = fresh }
                        .let { fresh -> fresh to true }
            }
            if (!owned) {
                deferred.await()?.let { sites -> return sites }
                continue
            }
            return ownTileLoad(tile, deferred)
        }
    }

    private suspend fun ownTileLoad(
        tile: LaunchSiteSnapshotTile,
        deferred: CompletableDeferred<List<ParaglidingLaunchSite>?>,
    ): List<ParaglidingLaunchSite> {
        val result = runCatching { fetchTileSites(tile) }
        val failure = result.exceptionOrNull()
        if (failure is CancellationException || failure?.isFatalRuntimeError() == true) {
            withContext(NonCancellable) { tileMutex.withLock { pendingTiles.remove(tile.path) } }
            deferred.complete(null)
            throw failure
        }
        // A single failing tile degrades to a partial result instead of failing the whole map.
        val sites = result.getOrDefault(emptyList())
        withContext(NonCancellable) {
            tileMutex.withLock {
                pendingTiles.remove(tile.path)
                if (sites.isNotEmpty()) storeInCache(tile.path, sites)
            }
        }
        deferred.complete(sites)
        return sites
    }

    private suspend fun fetchTileSites(tile: LaunchSiteSnapshotTile): List<ParaglidingLaunchSite> =
        source.loadTile(tile).features.mapNotNull(ParaglidingEarthFeature::toDomainModel)

    private fun touchCache(
        path: String,
        cached: List<ParaglidingLaunchSite>,
    ): List<ParaglidingLaunchSite> {
        cachedTiles.remove(path)
        cachedTiles[path] = cached
        return cached
    }

    private fun storeInCache(path: String, sites: List<ParaglidingLaunchSite>) {
        cachedTiles.remove(path)
        cachedTiles[path] = sites
        while (cachedTiles.size > maxCachedTiles) {
            val oldest = cachedTiles.keys.firstOrNull() ?: break
            cachedTiles.remove(oldest)
        }
    }

    private fun squaredDistanceToCenter(
        bounds: LaunchSiteBounds,
        site: ParaglidingLaunchSite,
    ): Double {
        val centerLatitude = (bounds.north + bounds.south) / 2.0
        val centerLongitude = (bounds.west + bounds.east) / 2.0
        val deltaLatitude = site.latitude - centerLatitude
        val deltaLongitude = site.longitude - centerLongitude
        return deltaLatitude * deltaLatitude + deltaLongitude * deltaLongitude
    }

    private companion object {
        // The nearest 150 sites to the viewport centre: the same cap the Android app used with the
        // live API, which keeps dense regions at low zoom readable without marker clustering.
        const val MAX_RESULTS = 150
        const val MAX_CACHED_TILES = 128
    }
}
