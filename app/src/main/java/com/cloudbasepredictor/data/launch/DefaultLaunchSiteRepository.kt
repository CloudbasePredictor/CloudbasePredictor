package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.di.IoDispatcher
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Android launch sites: the shared snapshot repository on the IO dispatcher, skipped entirely while
 * the Settings switch hides launch sites.
 */
@SingleIn(AppScope::class)
class DefaultLaunchSiteRepository @Inject constructor(
    private val snapshotRepository: StaticLaunchSiteRepository,
    private val launchSiteDisplayRepository: LaunchSiteDisplayRepository,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : LaunchSiteRepository {
    override suspend fun getLaunchSites(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite> {
        if (!launchSiteDisplayRepository.showLaunchSites.value) return emptyList()
        val sites = withContext(ioDispatcher) { snapshotRepository.getLaunchSites(bounds) }
        return sites.takeIf { launchSiteDisplayRepository.showLaunchSites.value }.orEmpty()
    }

    override suspend fun getLaunchSitesOrFail(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite> {
        if (!launchSiteDisplayRepository.showLaunchSites.value) return emptyList()
        val sites = withContext(ioDispatcher) { snapshotRepository.getLaunchSitesOrFail(bounds) }
        return sites.takeIf { launchSiteDisplayRepository.showLaunchSites.value }.orEmpty()
    }
}
