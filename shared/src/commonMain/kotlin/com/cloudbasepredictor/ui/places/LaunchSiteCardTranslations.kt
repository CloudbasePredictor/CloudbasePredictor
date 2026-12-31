package com.cloudbasepredictor.ui.places

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.cloudbasepredictor.model.ParaglidingLaunchSite

/** For the lifetime of a visible card. Each selection owns its result, including after cancellation. */
@Composable
fun rememberLaunchSiteCardTranslations(
    site: ParaglidingLaunchSite?,
    appLanguage: String,
    load: suspend (ParaglidingLaunchSite, String) -> ParaglidingLaunchSite,
): ParaglidingLaunchSite? {
    if (site == null) return null
    val result = remember(site, appLanguage) { mutableStateOf(site) }
    LaunchedEffect(result) { result.value = load(site, appLanguage) }
    return result.value
}
