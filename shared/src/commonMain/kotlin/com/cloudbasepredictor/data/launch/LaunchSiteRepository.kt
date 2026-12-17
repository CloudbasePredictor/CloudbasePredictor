package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.model.ParaglidingLaunchSite

/**
 * Loads paragliding launch sites for a normalized [LaunchSiteBounds]. Both apps back this with
 * [StaticLaunchSiteRepository], which reads the snapshot published with the web app on GitHub Pages.
 */
interface LaunchSiteRepository {
    suspend fun getLaunchSites(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite>
}
