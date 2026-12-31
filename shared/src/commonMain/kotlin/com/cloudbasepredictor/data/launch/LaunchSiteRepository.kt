package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Loads paragliding launch sites for a normalized [LaunchSiteBounds]. Both apps back this with
 * [StaticLaunchSiteRepository], which reads the combined database published by the repository launch-sites.
 */
interface LaunchSiteRepository {
    suspend fun getLaunchSites(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite>

    /** Translations loaded in the background after the map has read its tiles. */
    fun translations(language: String): Flow<LaunchTextCatalog> = emptyFlow()

    /**
     * As [getLaunchSites], but throws [LaunchSitesUnavailableException] when none of the sites of [bounds]
     * could be read, so that a list can tell "none here" from "did not load".
     */
    suspend fun getLaunchSitesOrFail(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite> = getLaunchSites(bounds)

    /** As [getLaunchSites], and tells whether a part of [bounds] did not load, so that the map can try again. */
    suspend fun loadLaunchSites(bounds: LaunchSiteBounds): LoadedLaunchSites =
        LoadedLaunchSites(getLaunchSites(bounds), isComplete = true)
}

/** The launch sites of an area; without [isComplete] some or all of them could not be read. */
class LoadedLaunchSites(val sites: List<ParaglidingLaunchSite>, val isComplete: Boolean)

/** The launch sites of an area could not be read: the snapshot did not load. */
class LaunchSitesUnavailableException(cause: Throwable? = null) :
    Exception("The launch sites did not load", cause)
