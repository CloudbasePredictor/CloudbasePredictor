package com.cloudbasepredictor.model

/** A favorite ([SavedPlace.isFavorite]) that sits on top of a launch site (within the colocation threshold). */
data class FavoriteLaunchSite(
    val favorite: SavedPlace,
    val launchSite: ParaglidingLaunchSite,
)

/** Favorites and launch sites closer than this are treated as the same point and merged into one marker. */
const val COLOCATED_MARKER_THRESHOLD_METERS: Double = 30.0

/**
 * Greedily pairs each favorite with the nearest launch site within [thresholdMeters], using each
 * favorite and each launch site at most once (closest candidate wins; ties broken by favorite id then
 * launch-site id). This mirrors the Android map so a favorite saved on a launch renders as a single
 * merged marker instead of two overlapping ones. Only [SavedPlace.isFavorite] places are eligible.
 */
fun mergeColocatedFavoriteLaunchSites(
    favorites: List<SavedPlace>,
    launchSites: List<ParaglidingLaunchSite>,
    thresholdMeters: Double = COLOCATED_MARKER_THRESHOLD_METERS,
): List<FavoriteLaunchSite> {
    val candidates = favorites
        .filter { place -> place.isFavorite }
        .flatMap { favorite ->
            launchSites.mapNotNull { launchSite ->
                colocationCandidate(favorite, launchSite, thresholdMeters)
            }
        }
        .sortedWith(colocationComparator())

    val usedFavoriteIds = mutableSetOf<String>()
    val usedLaunchSiteIds = mutableSetOf<String>()
    return candidates.mapNotNull { candidate ->
        val fresh = usedFavoriteIds.add(candidate.favorite.id) &&
            usedLaunchSiteIds.add(candidate.launchSite.id)
        if (fresh) candidate.toColocation() else null
    }
}

/**
 * The single nearest launch site colocated with [favorite] within [thresholdMeters], or null when the
 * place is not a favorite or nothing is close enough. Used to resolve a selected favorite to its
 * merged marker.
 */
fun nearestColocatedLaunchSite(
    favorite: SavedPlace,
    launchSites: List<ParaglidingLaunchSite>,
    thresholdMeters: Double = COLOCATED_MARKER_THRESHOLD_METERS,
): FavoriteLaunchSite? {
    if (!favorite.isFavorite) return null
    return launchSites
        .mapNotNull { launchSite -> colocationCandidate(favorite, launchSite, thresholdMeters) }
        .minWithOrNull(colocationComparator())
        ?.toColocation()
}

private data class ColocationCandidate(
    val favorite: SavedPlace,
    val launchSite: ParaglidingLaunchSite,
    val distanceMeters: Double,
) {
    fun toColocation(): FavoriteLaunchSite = FavoriteLaunchSite(favorite, launchSite)
}

private fun colocationCandidate(
    favorite: SavedPlace,
    launchSite: ParaglidingLaunchSite,
    thresholdMeters: Double,
): ColocationCandidate? {
    val distanceMeters = globeDistanceMeters(
        latitude1 = favorite.latitude,
        longitude1 = favorite.longitude,
        latitude2 = launchSite.latitude,
        longitude2 = launchSite.longitude,
    )
    if (distanceMeters > thresholdMeters) return null
    return ColocationCandidate(favorite, launchSite, distanceMeters)
}

private fun colocationComparator(): Comparator<ColocationCandidate> {
    return compareBy<ColocationCandidate> { candidate -> candidate.distanceMeters }
        .thenBy { candidate -> candidate.favorite.id }
        .thenBy { candidate -> candidate.launchSite.id }
}
