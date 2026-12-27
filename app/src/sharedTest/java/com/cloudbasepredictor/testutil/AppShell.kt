package com.cloudbasepredictor.testutil

import android.content.pm.ActivityInfo
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.ui.panes.MainNavigationItem
import com.cloudbasepredictor.ui.panes.MainNavigationRail
import com.cloudbasepredictor.ui.preview.PreviewData
import com.cloudbasepredictor.ui.screens.about.AboutScreen
import com.cloudbasepredictor.ui.screens.settings.SettingsScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.then
import androidx.compose.ui.text.intl.LocaleList
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.compose.rememberNavController
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.cloudbasepredictor.data.storage.InMemoryKeyValueStorage
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.ui.navigation.CloudbaseNavGraph
import com.cloudbasepredictor.ui.navigation.MapDestinationState
import com.cloudbasepredictor.ui.panes.PaneArrangement
import com.cloudbasepredictor.ui.panes.PanePreferences
import com.cloudbasepredictor.ui.panes.WindowLayout
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.ForecastScreen
import com.cloudbasepredictor.ui.screens.map.MapScreen
import com.cloudbasepredictor.ui.screens.map.MapUiState
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.abs

/** Which of the forecast and the map the window shows. */
internal enum class ShownPanes(val forecast: Boolean, val map: Boolean) {
    BOTH(forecast = true, map = true),
    FORECAST(forecast = true, map = false),
    MAP(forecast = false, map = true),
}

/** A page of the settings beside the rail, instead of the panes. */
internal enum class ShellPage { SETTINGS, ABOUT }

/** System bars and a cutout in dp, as the window of a device has them. */
internal data class SystemInsets(
    val name: String,
    val statusBar: Float = 0f,
    val navigationBar: Side = Side.NONE,
    val navigationBarSize: Float = 0f,
    /** False for gesture navigation: the bar takes room but has nothing to tap. */
    val isTappable: Boolean = true,
    val leftCutout: Float = 0f,
) {
    enum class Side { NONE, BOTTOM, RIGHT }

    val left get() = leftCutout
    val top get() = statusBar
    val right get() = if (navigationBar == Side.RIGHT) navigationBarSize else 0f
    val bottom get() = if (navigationBar == Side.BOTTOM) navigationBarSize else 0f

    fun compat(density: Float): WindowInsetsCompat {
        fun px(dp: Float) = Math.round(dp * density)
        val navigation = Insets.of(0, 0, px(right), px(bottom))
        return WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(top), 0, 0))
            .setInsets(WindowInsetsCompat.Type.navigationBars(), navigation)
            .setInsets(WindowInsetsCompat.Type.tappableElement(), if (isTappable) navigation else Insets.NONE)
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(px(left), 0, 0, 0))
            .build()
    }

    override fun toString() = name

    companion object {
        val NONE = SystemInsets("no insets")

        /** A phone or tablet on its side: the camera cutout on the left, three buttons on the right. */
        val SIDEWAYS = SystemInsets(
            "status bar, cutout left, buttons right",
            statusBar = 24f,
            navigationBar = Side.RIGHT,
            navigationBarSize = 48f,
            leftCutout = 48f,
        )
        val GESTURES = SystemInsets(
            "status bar, gesture bar",
            statusBar = 24f,
            navigationBar = Side.BOTTOM,
            navigationBarSize = 24f,
            isTappable = false,
        )
        val BUTTONS = SystemInsets(
            "status bar, three buttons",
            statusBar = 24f,
            navigationBar = Side.BOTTOM,
            navigationBarSize = 48f,
        )
    }
}

/**
 * The real navigation graph in a [window], with the real forecast and map screens on fixture data. The
 * layout is the one the app must pick: [isShort] and [arrangement] follow the window unless insets at
 * its sides leave less width.
 */
internal data class ShellCase(
    val window: LargeWindow,
    val panes: ShownPanes,
    val mode: ForecastMode = ForecastMode.THERMIC,
    val language: String = "en",
    val fontScale: Float = 1f,
    val insets: SystemInsets = SystemInsets.NONE,
    val isShort: Boolean = window.isShort,
    val arrangement: PaneArrangement? = window.arrangement,
    val mapState: MapUiState = MapUiState(),
    val page: ShellPage? = null,
) {
    val layout get() = WindowLayout(hasNavigationRail = true, isShort = isShort, arrangement = arrangement)

    override fun toString() = listOfNotNull(
        "$window",
        page?.name?.lowercase() ?: panes.name.lowercase(),
        mode.name.lowercase(),
        language,
        "font $fontScale",
        insets.takeIf { it != SystemInsets.NONE }?.name,
    ).joinToString(" ")
}

/** What the composition inside the overrides saw, in pixels. */
internal class SeenWindow {
    var width = 0
    var height = 0
    var density = 0f
    var safeDrawing = listOf(0, 0, 0, 0)
}

/** The place that every case opens; the forecast itself shows the fixture's place. */
internal val ShellPlace = PlaceLocation(latitude = 47.66, longitude = 11.52, name = "Brauneck Süd")

/**
 * Shows each case in turn, in one composition, and returns after the forecast of the case is open.
 * Every case of one rule must have the orientation of its host: the host activity is turned to it first,
 * because a window forced wider than the host gets a density below one pixel per dp, at which text
 * measures differently from a real large display.
 */
internal class AppShell(
    private val rule: AndroidComposeTestRule<*, ComponentActivity>,
    private val isLandscape: Boolean,
    private val forecast: (ForecastMode) -> ForecastReadyUiState,
) {
    private var current by mutableStateOf<Shown?>(null)
    private var mapDestination: MapDestinationState? = null
    private val densities = mutableMapOf<LargeWindow, Float>()
    val seen = SeenWindow()

    private class Shown(val case: ShellCase, val preferences: PanePreferences, val insets: WindowInsetsCompat)

    /** The host turned to the orientation of the cases, for as long as [block] runs. */
    fun <T> onTurnedHost(block: () -> T): T {
        // The system may replace the host once more after the turn, when it corrects the size of the window.
        val setContentOfNewHost = ActivityLifecycleCallback { host, stage ->
            if (stage == Stage.CREATED && host is ComponentActivity) host.setContent { Content() }
        }
        val hosts = ActivityLifecycleMonitorRegistry.getInstance()
        hosts.addLifecycleCallback(setContentOfNewHost)
        try {
            rule.runOnUiThread {
                rule.activity.setContent { Content() }
                rule.activity.requestedOrientation = if (isLandscape) {
                    ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                } else {
                    ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                }
            }
            rule.waitUntil(TURN_TIMEOUT_MILLIS) {
                rule.activity.resources.configuration.run { (screenWidthDp > screenHeightDp) == isLandscape }
            }
            return block()
        } finally {
            hosts.removeLifecycleCallback(setContentOfNewHost)
        }
    }

    @Composable
    private fun Content() {
        val shown = current ?: return
        key(shown) {
            DeviceConfigurationOverride(
                // The insets override hosts its content in a view of its own, where the window is the
                // real one again, so it has to come first.
                DeviceConfigurationOverride.WindowInsets(shown.insets) then
                    DeviceConfigurationOverride.WindowSize(shown.case.window.size) then
                    DeviceConfigurationOverride.FontScale(shown.case.fontScale) then
                    DeviceConfigurationOverride.Locales(LocaleList(shown.case.language)),
            ) {
                CloudbasePredictorTheme {
                    Box(Modifier.fillMaxSize().testTag(LAYOUT_SCREEN_TAG)) {
                        Recorder()
                        when (val page = shown.case.page) {
                            null -> Shell(shown)
                            else -> PageBesideRail(page)
                        }
                    }
                }
            }
        }
    }

    /** Shows [case]; returns what is wrong with the window the case got, or null. */
    fun show(case: ShellCase): String? {
        require(case.window.isLandscape == isLandscape) { "$case needs the host turned the other way" }
        val density = if (case.insets == SystemInsets.NONE) {
            0f
        } else {
            // The insets are pixels at the density that the window size gives, so that comes first.
            densities[case.window] ?: run {
                display(case.copy(insets = SystemInsets.NONE), WindowInsetsCompat.Builder().build())
                seen.density
            }
        }
        display(case, case.insets.compat(density))
        densities[case.window] = seen.density
        return hostProblem(case)
    }

    /**
     * Shows every case in turn and runs [check] on each whose window is right. All problems are reported
     * together, so one run shows every broken case.
     */
    fun check(cases: List<ShellCase>, check: LayoutCheck.(ShellCase) -> Unit) = onTurnedHost {
        val problems = mutableListOf<String>()
        for (case in cases) {
            val started = System.nanoTime()
            val host = show(case)
            if (host != null) {
                problems += "$case: $host"
                continue
            }
            val shown = System.nanoTime()
            LayoutCheck(rule, LayoutCase(case.window.size, case.fontScale, case.language))
                .apply { check(case) }
                .problems.mapTo(problems) { "$case: $it" }
            val checked = System.nanoTime()
            Log.i(LOG_TAG, "$case: shown in ${(shown - started) / MILLIS} ms, checked in ${(checked - shown) / MILLIS}")
        }
        if (problems.isNotEmpty()) {
            throw AssertionError("${problems.size} layout problems:\n${problems.joinToString("\n")}")
        }
    }

    private fun display(case: ShellCase, insets: WindowInsetsCompat) {
        // The forecast opens from the map, which then closes where the case has the forecast alone.
        val preferences = PanePreferences(InMemoryKeyValueStorage())
        preferences.setMapOpen(case.layout, true)
        if (!case.panes.forecast) preferences.isForecastOpen = false
        mapDestination = null
        rule.runOnIdle { current = Shown(case, preferences, insets) }
        rule.waitForIdle()
        if (case.panes.forecast && case.page == null) {
            rule.runOnIdle { checkNotNull(mapDestination) { "no map before the forecast" }.onOpenForecast(ShellPlace) }
            rule.waitForIdle()
            if (!case.panes.map) {
                rule.runOnIdle { preferences.setMapOpen(case.layout, false) }
                rule.waitForIdle()
            }
        }
    }

    private fun hostProblem(case: ShellCase): String? {
        val width = seen.width / seen.density
        val height = seen.height / seen.density
        val expectedInsets = listOf(case.insets.left, case.insets.top, case.insets.right, case.insets.bottom)
            .map { Math.round(it * seen.density) }
        return when {
            abs(width - case.window.width) > 1 || abs(height - case.window.height) > 1 ->
                "the content sees a $width x $height dp window"
            seen.density < 1f -> "the window has only ${seen.density} px per dp; turn the host"
            seen.safeDrawing.zip(expectedInsets).any { (a, b) -> abs(a - b) > 1 } ->
                "the content sees insets ${seen.safeDrawing} px, not $expectedInsets"
            else -> null
        }
    }

    @Composable
    private fun Recorder() {
        val density = LocalDensity.current
        val size = LocalWindowInfo.current.containerSize
        val insets = WindowInsets.safeDrawing
        val direction = LocalLayoutDirection.current
        val sides = listOf(
            insets.getLeft(density, direction),
            insets.getTop(density),
            insets.getRight(density, direction),
            insets.getBottom(density),
        )
        SideEffect {
            seen.width = size.width
            seen.height = size.height
            seen.density = density.density
            seen.safeDrawing = sides
        }
    }

    @Composable
    private fun Shell(shown: Shown) {
        CloudbaseNavGraph(
            navController = rememberNavController(),
            panePreferences = shown.preferences,
            mapDestination = { state ->
                mapDestination = state
                Box(Modifier.fillMaxSize().testTag(SHELL_MAP_PANE)) {
                    // The map itself draws nothing in inspection mode; only its controls matter.
                    CompositionLocalProvider(LocalInspectionMode provides true) {
                        MapScreen(
                            uiState = shown.case.mapState,
                            onMapTapped = { _, _ -> },
                            onFavoriteTapped = {},
                            onLaunchSiteTapped = {},
                            onOpenForecast = {},
                            onSaveCameraPosition = { _, _, _ -> },
                            onFavoritesClick = state.onFavoritesClick,
                            onOpenSettings = state.onOpenSettings,
                            hasNavigationRail = state.hasNavigationRail,
                            pane = state.pane,
                        )
                    }
                }
            },
            forecastDestination = { state ->
                Box(Modifier.fillMaxSize().testTag(SHELL_FORECAST_PANE)) {
                    ForecastScreen(
                        uiState = forecast(shown.case.mode),
                        onDateSelected = {},
                        onOpenMap = state.onOpenMap,
                        layout = state.layout,
                        onClose = state.onClose,
                        isBesideMap = state.isBesideMap,
                    )
                }
            },
            favoritesDialogs = {},
        )
    }

    /** The settings destination needs the app's view models, so the page stands beside a rail of its own. */
    @Composable
    private fun PageBesideRail(page: ShellPage) {
        val labels = MainNavigationItem.entries.associateWith { stringResource(it.label) }
        Row(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer)) {
            MainNavigationRail(label = labels::getValue, selected = setOf(MainNavigationItem.SETTINGS), onClick = {})
            Surface(Modifier.weight(1f)) {
                when (page) {
                    ShellPage.SETTINGS -> SettingsScreen(
                        dataSource = PreviewData.settingsRealDataSource,
                        onDataSourceChanged = {},
                        theme = PreviewData.settingsAutoTheme,
                        onThemeChanged = {},
                        language = AppLanguage.SYSTEM,
                        onLanguageChanged = {},
                        unitPreset = PreviewData.settingsMetricMpsUnits,
                        onUnitPresetChanged = {},
                        showLaunchSites = PreviewData.settingsShowLaunchSites,
                        onShowLaunchSitesChanged = {},
                        startWithFavorites = PreviewData.settingsStartWithFavorites,
                        onStartWithFavoritesChanged = {},
                        showFoehn = PreviewData.settingsShowFoehn,
                        onShowFoehnChanged = {},
                        onBack = null,
                        onOpenAbout = {},
                    )
                    ShellPage.ABOUT -> AboutScreen(onBack = {})
                }
            }
        }
    }

    /** Saves the content of the current case, without the system bars, as [name] for the screenshot lanes. */
    fun capture(name: String) {
        saveScreenshot(name, rule.onNodeWithTag(LAYOUT_SCREEN_TAG).captureToImage())
    }

    private companion object {
        const val TURN_TIMEOUT_MILLIS = 10_000L
        const val LOG_TAG = "AppShell"
        const val MILLIS = 1_000_000
    }
}

/** The rail labels of the app. */
private val MainNavigationItem.label: Int
    get() = when (this) {
        MainNavigationItem.FAVORITES -> R.string.cd_favorites
        MainNavigationItem.MAP -> R.string.settings_map
        MainNavigationItem.FORECAST -> R.string.title_forecast
        MainNavigationItem.SETTINGS -> R.string.cd_settings
    }

/** Tags of boxes around the destinations, whose bounds are the panes. */
internal const val SHELL_FORECAST_PANE = "shell_forecast_pane"
internal const val SHELL_MAP_PANE = "shell_map_pane"
