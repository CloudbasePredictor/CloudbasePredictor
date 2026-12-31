package com.cloudbasepredictor.web.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.launch.LaunchSiteBounds
import com.cloudbasepredictor.data.launch.LaunchSiteRepository
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.web.i18n.browserLanguageTag
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

@Composable
internal fun rememberLaunchSites(
    repository: LaunchSiteRepository,
    bounds: LaunchSiteBounds?,
    isShown: Boolean,
    networkReturns: StateFlow<Int>,
): List<ParaglidingLaunchSite> {
    var launchSites by remember { mutableStateOf<List<ParaglidingLaunchSite>>(emptyList()) }
    // Reloads whenever the toggle flips or the normalized viewport key changes; the previous request
    // is cancelled automatically. When disabled, nothing is requested (not even the manifest).
    LaunchedEffect(repository, isShown, bounds?.key, networkReturns) {
        if (!isShown || bounds == null) {
            launchSites = emptyList()
        } else {
            repository.showLaunchSites(bounds, networkReturns) { launchSites = it }
        }
    }
    return launchSites
}

@Composable
internal fun rememberLaunchTranslations(
    repository: LaunchSiteRepository, isShown: Boolean, appLanguage: AppLanguage,
): LaunchTextCatalog? {
    val language = appLanguage.languageTag ?: browserLanguageTag() ?: "en"
    val flow = remember(repository, isShown, language) {
        if (isShown) repository.translations(language) else emptyFlow()
    }
    val catalog by flow.collectAsState(initial = null)
    return catalog?.takeIf { isShown && it.language == language }
}

/** Shows partial results immediately and retries the same bounds on a return of the network. */
internal suspend fun LaunchSiteRepository.showLaunchSites(
    bounds: LaunchSiteBounds,
    networkReturns: StateFlow<Int>,
    show: (List<ParaglidingLaunchSite>) -> Unit,
) {
    while (true) {
        val seen = networkReturns.value
        val loaded = loadLaunchSites(bounds)
        show(loaded.sites)
        if (loaded.isComplete) return
        networkReturns.first { it != seen }
    }
}
