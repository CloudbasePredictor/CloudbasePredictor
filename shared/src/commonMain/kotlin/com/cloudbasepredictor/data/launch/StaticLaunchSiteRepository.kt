package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.normalizedLongitude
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
 * converts the records with the shared [toDomainModel] rule, filters to the exact viewport, and
 * returns the closest results.
 *
 * All state is guarded so overlapping viewport requests do not fetch the same tile twice; a single
 * failing tile degrades to a partial result instead of failing the whole map.
 *
 * [getNameIndex] reads the snapshot's name index, for search by name.
 */
class StaticLaunchSiteRepository(
    private val source: LaunchSiteSnapshotSource,
    private val maxResults: Int = MAX_RESULTS,
    private val maxCachedTiles: Int = MAX_CACHED_TILES,
) : LaunchSiteRepository {
    private val manifestMutex = Mutex()
    private var cachedManifest: LaunchSiteSnapshotManifest? = null

    private val tileMutex = Mutex()
    private val cachedTiles = LinkedHashMap<String, List<ParaglidingLaunchSite>>()
    private val pendingTiles = HashMap<String, CompletableDeferred<TileSites?>>()

    override suspend fun getLaunchSites(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite> =
        loadLaunchSites(bounds).sites

    override suspend fun loadLaunchSites(bounds: LaunchSiteBounds): LoadedLaunchSites {
        val tiles = loadSites(bounds) ?: return LoadedLaunchSites(emptyList(), isComplete = false)
        val sites = selectVisibleSites(bounds, tiles.flatMap(TileSites::sites))
        return LoadedLaunchSites(sites, isComplete = tiles.none(TileSites::failed))
    }

    override suspend fun getLaunchSitesOrFail(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite> {
        val tiles = loadSites(bounds) ?: throw LaunchSitesUnavailableException()
        if (tiles.isNotEmpty() && tiles.all(TileSites::failed)) throw LaunchSitesUnavailableException()
        return selectVisibleSites(bounds, tiles.flatMap(TileSites::sites))
    }

    /** The tiles of [bounds]; null when the manifest did not load. */
    private suspend fun loadSites(bounds: LaunchSiteBounds): List<TileSites>? {
        val manifest = loadManifestOnce() ?: return null
        val tiles = manifest.launches.tiles.filter { bounds.intersects(it.bounds()) }
        return coroutineScope {
            tiles.map { tile -> async { loadTileSites(tile, manifest.sources) } }.awaitAll()
        }
    }

    /**
     * The name index of the snapshot: a copy the source holds locally first, else the index the manifest names.
     * Null when it cannot be read (no network on the web, no index anywhere, a damaged file). Each call loads
     * and parses it again; search keeps the one it loaded.
     */
    @Suppress("TooGenericExceptionCaught")
    suspend fun getNameIndex(): LaunchSiteNameIndex? {
        return try {
            source.loadLocalNameIndex() ?: source.loadNameIndex(loadManifestOnce()?.launches)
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
            .sortedBy { bounds.squaredDistanceToCenter(it) }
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
    private suspend fun loadTileSites(
        tile: LaunchSiteSnapshotTile,
        sources: List<LaunchSiteSnapshotSourceInfo>,
    ): TileSites {
        while (true) {
            val (deferred, owned) = tileMutex.withLock {
                cachedTiles[tile.path]?.let { cached -> return TileSites(touchCache(tile.path, cached)) }
                pendingTiles[tile.path]?.let { existing -> existing to false }
                    ?: CompletableDeferred<TileSites?>()
                        .also { fresh -> pendingTiles[tile.path] = fresh }
                        .let { fresh -> fresh to true }
            }
            if (!owned) {
                deferred.await()?.let { sites -> return sites }
                continue
            }
            return ownTileLoad(tile, sources, deferred)
        }
    }

    private suspend fun ownTileLoad(
        tile: LaunchSiteSnapshotTile,
        sources: List<LaunchSiteSnapshotSourceInfo>,
        deferred: CompletableDeferred<TileSites?>,
    ): TileSites {
        val result = runCatching { source.loadTile(tile).launches.mapNotNull { it.toDomainModel(sources) } }
        val failure = result.exceptionOrNull()
        if (failure is CancellationException || failure?.isFatalRuntimeError() == true) {
            withContext(NonCancellable) { tileMutex.withLock { pendingTiles.remove(tile.path) } }
            deferred.complete(null)
            throw failure
        }
        // A single failing tile degrades to a partial result instead of failing the whole map.
        val sites = TileSites(result.getOrDefault(emptyList()), failed = result.isFailure)
        withContext(NonCancellable) {
            tileMutex.withLock {
                pendingTiles.remove(tile.path)
                if (sites.sites.isNotEmpty()) storeInCache(tile.path, sites.sites)
            }
        }
        deferred.complete(sites)
        return sites
    }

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

    private companion object {
        // The nearest 150 sites to the viewport centre: the same cap the Android app used with the
        // live API, which keeps dense regions at low zoom readable without marker clustering.
        const val MAX_RESULTS = 150
        const val MAX_CACHED_TILES = 128
    }
}

/** The sites of one tile; [failed] when it did not load and stands for none. */
private class TileSites(val sites: List<ParaglidingLaunchSite>, val failed: Boolean = false)

private fun LaunchSiteBounds.squaredDistanceToCenter(site: ParaglidingLaunchSite): Double {
    val deltaLatitude = site.latitude - (north + south) / 2.0
    val deltaLongitude = normalizedLongitude(site.longitude - (west + east) / 2.0)
    return deltaLatitude * deltaLatitude + deltaLongitude * deltaLongitude
}
