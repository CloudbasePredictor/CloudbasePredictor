@file:Suppress("FunctionNaming", "LongParameterList", "TooManyFunctions")

package com.cloudbasepredictor.web.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.map.MapLayerPreference
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.i18n.mapLayerLabel
import com.cloudbasepredictor.web.presentation.WebScreenTitle
import com.cloudbasepredictor.web.i18n.WebLanguages
import com.cloudbasepredictor.web.i18n.displayName
import com.cloudbasepredictor.web.i18n.WebStrings
import com.cloudbasepredictor.web.preferences.WebPreferencesState
import com.cloudbasepredictor.web.presentation.destinationColumnCount
import com.cloudbasepredictor.web.preview.WebDestinationPreviewData

@Composable
fun WebSettingsDestination(
    state: WebPreferencesState,
    onUnitPresetSelected: (UnitPreset) -> Unit,
    onThemePreferenceSelected: (ThemePreference) -> Unit,
    onMapLayerSelected: (MapLayerPreference) -> Unit,
    onStartWithFavoritesChanged: (Boolean) -> Unit,
    onForecastModelSelected: (ForecastModel) -> Unit,
    onShowLaunchSitesChanged: (Boolean) -> Unit,
    onShowFoehnChanged: (Boolean) -> Unit,
    onLanguageSelected: (AppLanguage) -> Unit,
    onOpenAbout: () -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = DestinationMaxWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(DestinationPadding),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(HeaderSpacing)) {
                WebScreenTitle(strings.settingsTitle, onBack)
                Text(
                    text = strings.settingsSubtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (destinationColumnCount(maxWidth.value) == 2) {
                    WideSettingsContent(
                        state = state,
                        onUnitPresetSelected = onUnitPresetSelected,
                        onThemePreferenceSelected = onThemePreferenceSelected,
                        onMapLayerSelected = onMapLayerSelected,
                        onStartWithFavoritesChanged = onStartWithFavoritesChanged,
                        onForecastModelSelected = onForecastModelSelected,
                        onShowLaunchSitesChanged = onShowLaunchSitesChanged,
                        onShowFoehnChanged = onShowFoehnChanged,
                        onLanguageSelected = onLanguageSelected,
                    )
                } else {
                    NarrowSettingsContent(
                        state = state,
                        onUnitPresetSelected = onUnitPresetSelected,
                        onThemePreferenceSelected = onThemePreferenceSelected,
                        onMapLayerSelected = onMapLayerSelected,
                        onStartWithFavoritesChanged = onStartWithFavoritesChanged,
                        onForecastModelSelected = onForecastModelSelected,
                        onShowLaunchSitesChanged = onShowLaunchSitesChanged,
                        onShowFoehnChanged = onShowFoehnChanged,
                        onLanguageSelected = onLanguageSelected,
                    )
                }
            }

            TextButton(onClick = onOpenAbout) { Text(strings.navAbout) }
        }
    }
}

@Composable
private fun WideSettingsContent(
    state: WebPreferencesState,
    onUnitPresetSelected: (UnitPreset) -> Unit,
    onThemePreferenceSelected: (ThemePreference) -> Unit,
    onMapLayerSelected: (MapLayerPreference) -> Unit,
    onStartWithFavoritesChanged: (Boolean) -> Unit,
    onForecastModelSelected: (ForecastModel) -> Unit,
    onShowLaunchSitesChanged: (Boolean) -> Unit,
    onShowFoehnChanged: (Boolean) -> Unit,
    onLanguageSelected: (AppLanguage) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SectionSpacing),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            UnitsSection(state.unitPreset, onUnitPresetSelected)
            ThemeSection(state.themePreference, onThemePreferenceSelected)
            StartupSection(state.startWithFavorites, onStartWithFavoritesChanged)
            LanguageSection(state.language, onLanguageSelected)
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(SectionSpacing),
        ) {
            MapLayerSection(state.mapLayer, onMapLayerSelected)
            LaunchSitesSection(state.showLaunchSites, onShowLaunchSitesChanged)
            ForecastModelSection(state.forecastModel, onForecastModelSelected)
            FoehnSection(state.showFoehn, onShowFoehnChanged)
        }
    }
}

@Composable
private fun NarrowSettingsContent(
    state: WebPreferencesState,
    onUnitPresetSelected: (UnitPreset) -> Unit,
    onThemePreferenceSelected: (ThemePreference) -> Unit,
    onMapLayerSelected: (MapLayerPreference) -> Unit,
    onStartWithFavoritesChanged: (Boolean) -> Unit,
    onForecastModelSelected: (ForecastModel) -> Unit,
    onShowLaunchSitesChanged: (Boolean) -> Unit,
    onShowFoehnChanged: (Boolean) -> Unit,
    onLanguageSelected: (AppLanguage) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SectionSpacing)) {
        UnitsSection(state.unitPreset, onUnitPresetSelected)
        ThemeSection(state.themePreference, onThemePreferenceSelected)
        MapLayerSection(state.mapLayer, onMapLayerSelected)
        LaunchSitesSection(state.showLaunchSites, onShowLaunchSitesChanged)
        StartupSection(state.startWithFavorites, onStartWithFavoritesChanged)
        ForecastModelSection(state.forecastModel, onForecastModelSelected)
        FoehnSection(state.showFoehn, onShowFoehnChanged)
        LanguageSection(state.language, onLanguageSelected)
    }
}

@Composable
private fun UnitsSection(
    selected: UnitPreset,
    onSelected: (UnitPreset) -> Unit,
) {
    val strings = LocalWebStrings.current
    PreferenceOptionSection(
        title = strings.unitsTitle,
        description = strings.unitsDescription,
        options = UnitPreset.entries,
        selected = selected,
        onSelected = onSelected,
        label = { it.displayLabel(strings) },
        supportingText = { it.supportingText(strings) },
    )
}

@Composable
private fun ThemeSection(
    selected: ThemePreference,
    onSelected: (ThemePreference) -> Unit,
) {
    val strings = LocalWebStrings.current
    PreferenceOptionSection(
        title = strings.themeTitle,
        description = strings.themeDescription,
        options = ThemePreference.entries,
        selected = selected,
        onSelected = onSelected,
        label = { it.displayLabel(strings) },
        supportingText = { it.supportingText(strings) },
    )
}

@Composable
private fun MapLayerSection(
    selected: MapLayerPreference,
    onSelected: (MapLayerPreference) -> Unit,
) {
    val strings = LocalWebStrings.current
    PreferenceOptionSection(
        title = strings.mapLayerTitle,
        description = strings.mapLayerDescription,
        options = MapLayerPreference.entries,
        selected = selected,
        onSelected = onSelected,
        label = { strings.mapLayerLabel(it) },
        supportingText = { it.supportingText(strings) },
    )
}

@Composable
private fun ForecastModelSection(
    selected: ForecastModel,
    onSelected: (ForecastModel) -> Unit,
) {
    val strings = LocalWebStrings.current
    PreferenceOptionSection(
        title = strings.forecastModelTitle,
        description = strings.forecastModelDescription,
        options = ForecastModel.entries,
        selected = selected,
        onSelected = onSelected,
        label = ForecastModel::displayName,
        supportingText = ForecastModel::description,
    )
}

@Composable
private fun LaunchSitesSection(
    showLaunchSites: Boolean,
    onChanged: (Boolean) -> Unit,
) {
    val strings = LocalWebStrings.current
    SwitchSection(
        title = strings.launchSitesTitle,
        description = strings.launchSitesDescription,
        label = strings.launchSitesToggleLabel,
        supportingText = strings.launchSitesToggleDescription,
        checked = showLaunchSites,
        onChanged = onChanged,
    )
}

@Composable
private fun StartupSection(
    startWithFavorites: Boolean,
    onChanged: (Boolean) -> Unit,
) {
    val strings = LocalWebStrings.current
    SwitchSection(
        title = strings.startupTitle,
        description = strings.startupDescription,
        label = strings.startupToggleLabel,
        supportingText = strings.startupToggleDescription,
        checked = startWithFavorites,
        onChanged = onChanged,
        control = strings.startupToggleControl,
    )
}

@Composable
private fun FoehnSection(
    showFoehn: Boolean,
    onChanged: (Boolean) -> Unit,
) {
    val strings = LocalWebStrings.current
    SwitchSection(
        title = strings.foehnTitle,
        description = strings.foehnDescription,
        label = strings.foehnToggleLabel,
        supportingText = strings.foehnToggleDescription,
        checked = showFoehn,
        onChanged = onChanged,
    )
}

/** A card with one switch. [control] names the switch for assistive technology. */
@Composable
private fun SwitchSection(
    title: String,
    description: String,
    label: String,
    supportingText: String,
    checked: Boolean,
    onChanged: (Boolean) -> Unit,
    control: String = label,
) {
    SettingsCard(title = title, description = description) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = checked,
                    role = Role.Switch,
                    onValueChange = onChanged,
                )
                .semantics {
                    contentDescription = if (checked) "$control checked" else "$control unchecked"
                }
                .padding(vertical = OptionVerticalPadding),
            horizontalArrangement = Arrangement.spacedBy(OptionSpacing),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(OptionTextSpacing),
            ) {
                Text(label, style = MaterialTheme.typography.bodyLarge)
                Text(
                    text = supportingText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = checked, onCheckedChange = null)
        }
    }
}

@Composable
private fun LanguageSection(
    selected: AppLanguage,
    onSelected: (AppLanguage) -> Unit,
) {
    val strings = LocalWebStrings.current
    PreferenceOptionSection(
        title = strings.languageTitle,
        description = strings.languageDescription,
        options = WebLanguages.menuOptions,
        selected = selected,
        onSelected = onSelected,
        label = { it.displayName },
        supportingText = { "" },
    )
}

@Composable
private fun <T> PreferenceOptionSection(
    title: String,
    description: String,
    options: List<T>,
    selected: T,
    onSelected: (T) -> Unit,
    label: (T) -> String,
    supportingText: (T) -> String,
) {
    SettingsCard(title = title, description = description) {
        Column(modifier = Modifier.selectableGroup()) {
            options.forEachIndexed { index, option ->
                if (index > 0) HorizontalDivider()
                PreferenceOption(
                    groupTitle = title,
                    label = label(option),
                    supportingText = supportingText(option),
                    selected = option == selected,
                    onSelected = { onSelected(option) },
                )
            }
        }
    }
}

@Composable
private fun PreferenceOption(
    groupTitle: String,
    label: String,
    supportingText: String,
    selected: Boolean,
    onSelected: () -> Unit,
) {
    val state = if (selected) LocalWebStrings.current.stateSelected else LocalWebStrings.current.stateNotSelected
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = selected,
                role = Role.RadioButton,
                onClick = onSelected,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = "$groupTitle option: $label $state"
            }
            .padding(vertical = OptionVerticalPadding),
        horizontalArrangement = Arrangement.spacedBy(OptionSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(OptionTextSpacing),
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = supportingText,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    description: String,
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
            Text(
                text = description,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            content()
        }
    }
}

private fun UnitPreset.displayLabel(strings: WebStrings): String = when (this) {
    UnitPreset.METRIC_KMH -> strings.unitMetricKmh
    UnitPreset.METRIC_MPS -> strings.unitMetricMps
    UnitPreset.IMPERIAL -> strings.unitImperial
    UnitPreset.AVIATION -> strings.unitAviation
}

private fun UnitPreset.supportingText(strings: WebStrings): String = when (this) {
    UnitPreset.METRIC_KMH -> strings.unitMetricKmhDescription
    UnitPreset.METRIC_MPS -> strings.unitMetricMpsDescription
    UnitPreset.IMPERIAL -> strings.unitImperialDescription
    UnitPreset.AVIATION -> strings.unitAviationDescription
}

private fun ThemePreference.displayLabel(strings: WebStrings): String = when (this) {
    ThemePreference.AUTO -> strings.themeSystem
    ThemePreference.LIGHT -> strings.themeLight
    ThemePreference.DARK -> strings.themeDark
}

private fun ThemePreference.supportingText(strings: WebStrings): String = when (this) {
    ThemePreference.AUTO -> strings.themeSystemDescription
    ThemePreference.LIGHT -> strings.themeLightDescription
    ThemePreference.DARK -> strings.themeDarkDescription
}

private fun MapLayerPreference.supportingText(strings: WebStrings): String = when (this) {
    MapLayerPreference.OPENFREEMAP -> strings.mapLayerOpenFreeMapDescription
    MapLayerPreference.OPENTOPOMAP -> strings.mapLayerOpenTopoMapDescription
    MapLayerPreference.NASA_GIBS -> strings.mapLayerNasaGibsDescription
    MapLayerPreference.ESRI_WORLD_IMAGERY -> strings.mapLayerEsriDescription
}

private val DestinationMaxWidth = 1_080.dp
private val DestinationPadding = 24.dp
private val SectionSpacing = 24.dp
private val HeaderSpacing = 8.dp
private val CardPadding = 20.dp
private val CardContentSpacing = 12.dp
private val OptionSpacing = 12.dp
private val OptionTextSpacing = 2.dp
private val OptionVerticalPadding = 12.dp

@Preview
@Composable
private fun WebSettingsDestinationPreview() {
    CloudbasePredictorTheme {
        WebSettingsDestination(
            state = WebDestinationPreviewData.preferences,
            onUnitPresetSelected = {},
            onThemePreferenceSelected = {},
            onMapLayerSelected = {},
            onStartWithFavoritesChanged = {},
            onForecastModelSelected = {},
            onShowLaunchSitesChanged = {},
            onShowFoehnChanged = {},
            onLanguageSelected = {},
            onOpenAbout = {},
            onBack = {},
        )
    }
}
