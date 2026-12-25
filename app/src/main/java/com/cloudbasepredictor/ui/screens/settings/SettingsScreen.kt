package com.cloudbasepredictor.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.datasource.DataSourcePreference
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.data.language.apply
import com.cloudbasepredictor.data.language.current
import com.cloudbasepredictor.data.theme.ThemePreference
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.ui.components.readableContentWidth
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import dev.zacsweers.metrox.viewmodel.metroViewModel

@Composable
fun SettingsRoute(
    onBack: (() -> Unit)?,
    onOpenAbout: () -> Unit,
    viewModel: SettingsViewModel = metroViewModel(),
) {
    val dataSource by viewModel.dataSourcePreference.collectAsStateWithLifecycle()
    val theme by viewModel.themePreference.collectAsStateWithLifecycle()
    val unitPreset by viewModel.unitPreset.collectAsStateWithLifecycle()
    val showLaunchSites by viewModel.showLaunchSites.collectAsStateWithLifecycle()
    val startWithFavorites by viewModel.startWithFavorites.collectAsStateWithLifecycle()
    val showFoehn by viewModel.showFoehn.collectAsStateWithLifecycle()

    SettingsScreen(
        dataSource = dataSource,
        onDataSourceChanged = viewModel::setDataSource,
        theme = theme,
        onThemeChanged = viewModel::setTheme,
        language = AppLanguage.current(),
        onLanguageChanged = { AppLanguage.apply(it) },
        unitPreset = unitPreset,
        onUnitPresetChanged = viewModel::setUnitPreset,
        showLaunchSites = showLaunchSites,
        onShowLaunchSitesChanged = viewModel::setShowLaunchSites,
        startWithFavorites = startWithFavorites,
        onStartWithFavoritesChanged = viewModel::setStartWithFavorites,
        showFoehn = showFoehn,
        onShowFoehnChanged = viewModel::setShowFoehn,
        onBack = onBack,
        onOpenAbout = onOpenAbout,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    dataSource: DataSourcePreference,
    onDataSourceChanged: (DataSourcePreference) -> Unit,
    theme: ThemePreference,
    onThemeChanged: (ThemePreference) -> Unit,
    language: AppLanguage,
    onLanguageChanged: (AppLanguage) -> Unit,
    unitPreset: UnitPreset,
    onUnitPresetChanged: (UnitPreset) -> Unit,
    showLaunchSites: Boolean,
    onShowLaunchSitesChanged: (Boolean) -> Unit,
    startWithFavorites: Boolean,
    onStartWithFavoritesChanged: (Boolean) -> Unit,
    showFoehn: Boolean,
    onShowFoehnChanged: (Boolean) -> Unit,
    onBack: (() -> Unit)?,
    onOpenAbout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 2.dp,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // Beside the navigation rail there is no page to go back to.
                    if (onBack != null) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back),
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.title_settings),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = if (onBack == null) {
                            Modifier.heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 12.dp)
                        } else {
                            Modifier
                        },
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .verticalScroll(rememberScrollState())
                    .readableContentWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // Data source dropdown
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_data_source),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val dataSourceLabels = mapOf(
                        DataSourcePreference.REAL to stringResource(R.string.settings_data_source_real),
                        DataSourcePreference.SIMULATED to stringResource(R.string.settings_data_source_simulated),
                        DataSourcePreference.FAKE to stringResource(R.string.settings_data_source_fake),
                    )
                    var expanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = expanded,
                        onExpandedChange = { expanded = it },
                    ) {
                        OutlinedTextField(
                            value = dataSourceLabels[dataSource] ?: dataSource.name,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = expanded,
                            onDismissRequest = { expanded = false },
                        ) {
                            DataSourcePreference.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(text = dataSourceLabels[option] ?: option.name) },
                                    onClick = {
                                        onDataSourceChanged(option)
                                        expanded = false
                                    },
                                )
                            }
                        }
                    }
                }

                // Theme dropdown
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_theme),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val themeLabels = mapOf(
                        ThemePreference.AUTO to stringResource(R.string.settings_theme_system),
                        ThemePreference.LIGHT to stringResource(R.string.settings_theme_light),
                        ThemePreference.DARK to stringResource(R.string.settings_theme_dark),
                    )
                    var themeExpanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = themeExpanded,
                        onExpandedChange = { themeExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = themeLabels[theme] ?: theme.name,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = themeExpanded) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = themeExpanded,
                            onDismissRequest = { themeExpanded = false },
                        ) {
                            ThemePreference.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(text = themeLabels[option] ?: option.name) },
                                    onClick = {
                                        onThemeChanged(option)
                                        themeExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }

                // Language dropdown
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_language),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val systemLanguageLabel = stringResource(R.string.settings_language_system)
                    val languageLabel = { option: AppLanguage ->
                        option.endonym ?: systemLanguageLabel
                    }
                    var languageExpanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = languageExpanded,
                        onExpandedChange = { languageExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = languageLabel(language),
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = languageExpanded) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = languageExpanded,
                            onDismissRequest = { languageExpanded = false },
                        ) {
                            AppLanguage.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(text = languageLabel(option)) },
                                    onClick = {
                                        onLanguageChanged(option)
                                        languageExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }

                // Units dropdown
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_units),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val unitLabels = mapOf(
                        UnitPreset.METRIC_KMH to stringResource(R.string.settings_units_metric_kmh),
                        UnitPreset.METRIC_MPS to stringResource(R.string.settings_units_metric_mps),
                        UnitPreset.IMPERIAL to stringResource(R.string.settings_units_imperial),
                        UnitPreset.AVIATION to stringResource(R.string.settings_units_aviation),
                    )
                    var unitExpanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded = unitExpanded,
                        onExpandedChange = { unitExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = unitLabels[unitPreset] ?: unitPreset.name,
                            onValueChange = {},
                            readOnly = true,
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = unitExpanded) },
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth(),
                        )
                        ExposedDropdownMenu(
                            expanded = unitExpanded,
                            onDismissRequest = { unitExpanded = false },
                        ) {
                            UnitPreset.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(text = unitLabels[option] ?: option.name) },
                                    onClick = {
                                        onUnitPresetChanged(option)
                                        unitExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_map),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_show_launch_sites),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = showLaunchSites,
                            onCheckedChange = onShowLaunchSitesChanged,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.settings_start_with_favorites),
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = startWithFavorites,
                            onCheckedChange = onStartWithFavoritesChanged,
                            modifier = Modifier.testTag(SettingsTestTags.START_WITH_FAVORITES_SWITCH),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.settings_forecast),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_show_foehn),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                text = stringResource(R.string.settings_show_foehn_description),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = showFoehn,
                            onCheckedChange = onShowFoehnChanged,
                        )
                    }
                }

                // About button
                OutlinedButton(onClick = onOpenAbout) {
                    Icon(
                        imageVector = Icons.Outlined.Info,
                        contentDescription = null,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                    Text(text = stringResource(R.string.action_about))
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenPreview() {
    CloudbasePredictorTheme {
        SettingsScreen(
            dataSource = PreviewData.settingsFakeDataSource,
            onDataSourceChanged = {},
            theme = PreviewData.settingsAutoTheme,
            onThemeChanged = {},
            language = AppLanguage.SYSTEM,
            onLanguageChanged = {},
            unitPreset =PreviewData.settingsMetricMpsUnits,
            onUnitPresetChanged = {},
            showLaunchSites = PreviewData.settingsShowLaunchSites,
            onShowLaunchSitesChanged = {},
            startWithFavorites = PreviewData.settingsStartWithFavorites,
            onStartWithFavoritesChanged = {},
            showFoehn = PreviewData.settingsShowFoehn,
            onShowFoehnChanged = {},
            onBack = {},
            onOpenAbout = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun SettingsScreenRealPreview() {
    CloudbasePredictorTheme {
        SettingsScreen(
            dataSource = PreviewData.settingsRealDataSource,
            onDataSourceChanged = {},
            theme = PreviewData.settingsDarkTheme,
            onThemeChanged = {},
            language = AppLanguage.SYSTEM,
            onLanguageChanged = {},
            unitPreset =PreviewData.settingsImperialUnits,
            onUnitPresetChanged = {},
            showLaunchSites = PreviewData.settingsShowLaunchSites,
            onShowLaunchSitesChanged = {},
            startWithFavorites = PreviewData.settingsStartWithFavorites,
            onStartWithFavoritesChanged = {},
            showFoehn = PreviewData.settingsShowFoehn,
            onShowFoehnChanged = {},
            onBack = {},
            onOpenAbout = {},
        )
    }
}

@Preview(
    showBackground = true,
    uiMode = android.content.res.Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun SettingsScreenDarkPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        SettingsScreen(
            dataSource = PreviewData.settingsRealDataSource,
            onDataSourceChanged = {},
            theme = PreviewData.settingsDarkTheme,
            onThemeChanged = {},
            language = AppLanguage.SYSTEM,
            onLanguageChanged = {},
            unitPreset =PreviewData.settingsAviationUnits,
            onUnitPresetChanged = {},
            showLaunchSites = false,
            onShowLaunchSitesChanged = {},
            startWithFavorites = false,
            onStartWithFavoritesChanged = {},
            showFoehn = false,
            onShowFoehnChanged = {},
            onBack = {},
            onOpenAbout = {},
        )
    }
}
