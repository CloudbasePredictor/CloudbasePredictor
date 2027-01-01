@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web.about

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.map.NASA_GIBS_SOURCE_NAME
import com.cloudbasepredictor.data.remote.OpenMeteoUsage
import com.cloudbasepredictor.data.search.GEONAMES_NAME
import com.cloudbasepredictor.data.search.GEONAMES_URL
import com.cloudbasepredictor.data.search.OPEN_METEO_GEOCODING_NAME
import com.cloudbasepredictor.data.search.OPEN_METEO_GEOCODING_URL
import com.cloudbasepredictor.data.terrain.TERRAIN_DATA_LIABILITY
import com.cloudbasepredictor.data.terrain.TERRAIN_DATA_NAME
import com.cloudbasepredictor.data.terrain.TERRAIN_DATA_NOTICE
import com.cloudbasepredictor.data.terrain.TERRAIN_DATA_URL
import com.cloudbasepredictor.model.LaunchSiteSources
import com.cloudbasepredictor.ui.preview.OpenMeteoUsagePreviewData
import com.cloudbasepredictor.ui.screens.about.OpenMeteoUsageLines
import com.cloudbasepredictor.ui.screens.about.ThirdPartyLicenses
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.WebBuildConfig
import com.cloudbasepredictor.web.forecast.WebForecastScreenPlatform
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.presentation.WebScreenTitle
import com.cloudbasepredictor.web.i18n.russianWebStrings

/** Opened from the settings, with the credits of the Android app's about screen. */
@Suppress("LongMethod")
@Composable
fun WebAboutDestination(
    readOpenMeteoUsage: suspend () -> OpenMeteoUsage,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uriHandler = LocalUriHandler.current
    val openUrl: (String) -> Unit = uriHandler::openUri
    val strings = LocalWebStrings.current
    // As it was when the screen opened; null until it is read.
    val openMeteoUsage by produceState<OpenMeteoUsage?>(null) { value = readOpenMeteoUsage() }
    var showsLicenses by rememberSaveable { mutableStateOf(false) }
    if (showsLicenses) {
        val close = { showsLicenses = false }
        WebForecastScreenPlatform.Dialog(
            title = strings.aboutOpenSourceLicenses,
            onDismiss = close,
            confirmActions = { TextButton(onClick = close) { Text(strings.actionClose) } },
            dismissAction = null,
        ) {
            ThirdPartyLicenses(loadError = strings.couldNotRefresh, retry = strings.actionRetry)
        }
    }
    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = ContentMaxWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(ContentPadding),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(HeaderSpacing)) {
                WebScreenTitle(strings.aboutTitle, onBack)
                Text(
                    text = "Cloudbase Predictor",
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = "${strings.aboutVersionPrefix} ${WebBuildConfig.VERSION} · ${strings.aboutPlatformWeb}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    text = strings.aboutFreeSoftware,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
                AboutLink(title = strings.aboutWebsite, url = strings.aboutWebsiteUrl, onOpenUrl = openUrl)
                AboutLink(title = strings.aboutSourceCode, url = SOURCE_CODE_URL, onOpenUrl = openUrl)
                AboutLink(title = strings.aboutPrivacyPolicy, url = PRIVACY_POLICY_URL, onOpenUrl = openUrl)
                AboutLink(title = strings.aboutFeedback, url = strings.aboutFeedbackUrl, onOpenUrl = openUrl)
                Text(
                    text = strings.aboutFeedbackDetail,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            AboutSection(title = strings.aboutDataSources) {
                AboutProvider(title = strings.aboutForecastData) {
                    AboutLink(title = "Open-Meteo", url = OPEN_METEO_URL, onOpenUrl = openUrl)
                    AboutLink(title = "CC BY 4.0", url = CC_BY_4_URL, onOpenUrl = openUrl)
                    Text(
                        text = strings.aboutForecastDataDetail,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    openMeteoUsage?.let { usage ->
                        OpenMeteoUsageLines(
                            usage = usage,
                            strings = strings.aboutOpenMeteoUsage,
                            formatDateTime = WebForecastScreenPlatform.rememberDateTimeFormat(),
                        )
                    }
                }
                AboutProvider(title = strings.aboutTerrain) {
                    AboutLink(title = TERRAIN_DATA_NAME, url = TERRAIN_DATA_URL, onOpenUrl = openUrl)
                    listOf(TERRAIN_DATA_NOTICE, TERRAIN_DATA_LIABILITY).forEach { sentence ->
                        Text(
                            text = sentence,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                AboutProvider(title = strings.launchSitesTitle) {
                    LaunchSiteSources.all.forEach { source ->
                        AboutLink(title = source.name, url = source.url, onOpenUrl = openUrl)
                        AboutLink(title = source.licence, url = source.licenceUrl, onOpenUrl = openUrl)
                    }
                    AboutLink(LaunchSiteSources.LICENCE, url = LaunchSiteSources.LICENCE_URL, onOpenUrl = openUrl)
                    AboutLink(LaunchSiteSources.NOTICE_NAME, url = LaunchSiteSources.NOTICE_URL, onOpenUrl = openUrl)
                    Text(
                        text = strings.aboutLaunchSitesDetail,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    AboutLink(LaunchSiteSources.DATABASE_NAME, LaunchSiteSources.CONTRIBUTE_URL, onOpenUrl = openUrl)
                    Text(
                        text = strings.aboutLaunchSitesContribute,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                AboutProvider(title = strings.aboutTownSearch) {
                    AboutLink(title = OPEN_METEO_GEOCODING_NAME, url = OPEN_METEO_GEOCODING_URL, onOpenUrl = openUrl)
                    AboutLink(title = GEONAMES_NAME, url = GEONAMES_URL, onOpenUrl = openUrl)
                    Text(
                        text = strings.aboutTownSearchDetail,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                AboutProvider(title = strings.aboutMapServices) {
                    AboutLink(title = "OpenFreeMap", url = OPENFREEMAP_URL, onOpenUrl = openUrl)
                    AboutLink(title = "OpenMapTiles", url = OPENMAPTILES_URL, onOpenUrl = openUrl)
                    AboutLink(title = "OpenStreetMap contributors", url = OPENSTREETMAP_URL, onOpenUrl = openUrl)
                    AboutLink(title = "OpenTopoMap", url = OPENTOPOMAP_URL, onOpenUrl = openUrl)
                    AboutLink(title = NASA_GIBS_SOURCE_NAME, url = NASA_GIBS_URL, onOpenUrl = openUrl)
                    AboutLink(title = "Esri World Imagery", url = ESRI_WORLD_IMAGERY_URL, onOpenUrl = openUrl)
                }
                AboutProvider(title = strings.aboutMapRendering) {
                    AboutLink(title = "MapLibre", url = MAPLIBRE_URL, onOpenUrl = openUrl)
                }
                AboutLink(title = strings.aboutOpenSourceLicenses, onClick = { showsLicenses = true })
            }
        }
    }
}

@Composable
private fun AboutSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(
            modifier = Modifier.padding(CardPadding),
            verticalArrangement = Arrangement.spacedBy(CardContentSpacing),
        ) {
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleLarge,
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

@Composable
private fun AboutProvider(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(ProviderSpacing)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        )
        content()
    }
}

@Composable
private fun AboutLink(
    title: String,
    url: String,
    onOpenUrl: (String) -> Unit,
) = AboutLink(title = title, onClick = { onOpenUrl(url) })

@Composable
private fun AboutLink(
    title: String,
    onClick: () -> Unit,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge.copy(
            color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline,
        ),
        modifier = Modifier
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = title
            },
    )
}

private const val SOURCE_CODE_URL = "https://github.com/CloudbasePredictor/CloudbasePredictor"
private const val PRIVACY_POLICY_URL = "https://cloudbasepredictor.github.io/CloudbasePredictor/privacy/"
private const val OPEN_METEO_URL = "https://open-meteo.com"
private const val CC_BY_4_URL = "https://creativecommons.org/licenses/by/4.0/"
private const val OPENFREEMAP_URL = "https://openfreemap.org"
private const val OPENMAPTILES_URL = "https://openmaptiles.org"
private const val OPENSTREETMAP_URL = "https://www.openstreetmap.org/copyright"
private const val OPENTOPOMAP_URL = "https://opentopomap.org/about"
private const val NASA_GIBS_URL =
    "https://www.earthdata.nasa.gov/engage/open-data-services-software/earthdata-developer-portal/gibs-api"
private const val ESRI_WORLD_IMAGERY_URL =
    "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer"
private const val MAPLIBRE_URL = "https://maplibre.org"


private val ContentMaxWidth = 1_080.dp
private val ContentPadding = 24.dp
private val SectionSpacing = 24.dp
private val HeaderSpacing = 8.dp
private val CardPadding = 20.dp
private val CardContentSpacing = 16.dp
private val ProviderSpacing = 6.dp

@Preview(name = "Web about", showBackground = true, widthDp = 1024, heightDp = 760)
@Composable
private fun WebAboutDestinationPreview() {
    CloudbasePredictorTheme {
        WebAboutDestination(readOpenMeteoUsage = { OpenMeteoUsagePreviewData.usage }, onBack = {})
    }
}

@Preview(name = "Web about, Russian", showBackground = true, widthDp = 1024, heightDp = 760)
@Composable
private fun WebAboutDestinationRussianPreview() {
    CloudbasePredictorTheme {
        CompositionLocalProvider(LocalWebStrings provides russianWebStrings) {
            WebAboutDestination(readOpenMeteoUsage = { OpenMeteoUsagePreviewData.usage }, onBack = {})
        }
    }
}
