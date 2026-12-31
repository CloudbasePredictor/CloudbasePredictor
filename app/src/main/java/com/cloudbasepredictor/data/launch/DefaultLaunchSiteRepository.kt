package com.cloudbasepredictor.data.launch

import com.cloudbasepredictor.data.preferences.UserPreferences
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
    private val userPreferences: UserPreferences,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : LaunchSiteRepository {
    override suspend fun getLaunchSites(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite> {
        if (!userPreferences.showLaunchSites.value) return emptyList()
        val sites = withContext(ioDispatcher) { snapshotRepository.getLaunchSites(bounds) }
        return sites.takeIf { userPreferences.showLaunchSites.value }.orEmpty()
    }

    override suspend fun loadTranslatedSite(site: ParaglidingLaunchSite, appLanguage: String): ParaglidingLaunchSite =
        withContext(ioDispatcher) { snapshotRepository.loadTranslatedSite(site, appLanguage) }

    override suspend fun loadLaunchSites(bounds: LaunchSiteBounds): LoadedLaunchSites {
        val hidden = LoadedLaunchSites(emptyList(), isComplete = true)
        if (!userPreferences.showLaunchSites.value) return hidden
        val loaded = withContext(ioDispatcher) { snapshotRepository.loadLaunchSites(bounds) }
        return loaded.takeIf { userPreferences.showLaunchSites.value } ?: hidden
    }

    override suspend fun getLaunchSitesOrFail(bounds: LaunchSiteBounds): List<ParaglidingLaunchSite> {
        if (!userPreferences.showLaunchSites.value) return emptyList()
        val sites = withContext(ioDispatcher) { snapshotRepository.getLaunchSitesOrFail(bounds) }
        return sites.takeIf { userPreferences.showLaunchSites.value }.orEmpty()
    }
}
