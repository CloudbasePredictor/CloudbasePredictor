@file:Suppress("FunctionNaming", "SwallowedException", "TooManyFunctions")

package com.cloudbasepredictor.web.forecast

import kotlinx.coroutines.flow.map
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.cloudbasepredictor.model.ForecastMode
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.ForecastPreviewTheme
import com.cloudbasepredictor.ui.screens.forecast.ForecastReadyUiState
import com.cloudbasepredictor.ui.screens.forecast.favoriteDialogInitialName
import com.cloudbasepredictor.ui.screens.forecast.views.CloudForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.StuveForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.ThermicForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.WindForecastView
import com.cloudbasepredictor.ui.screens.forecast.views.forecastWheelZoom
import com.cloudbasepredictor.web.WebDestination
import com.cloudbasepredictor.web.WebRouteState
import com.cloudbasepredictor.web.i18n.LocalWebStrings
import com.cloudbasepredictor.web.i18n.WebForecastErrorStrings
import com.cloudbasepredictor.web.i18n.WebStrings
import com.cloudbasepredictor.web.preferences.WebPreferencesState
import com.cloudbasepredictor.web.preview.WebPreviewData
import com.cloudbasepredictor.web.withSelectedDate
import com.cloudbasepredictor.data.forecast.ForecastLoadController
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.IncompleteForecastDataException
import com.cloudbasepredictor.data.forecast.forecastClock
import com.cloudbasepredictor.data.forecast.hasRequiredForecastInputs
import com.cloudbasepredictor.data.forecast.FORECAST_CACHE_RETENTION_MILLIS
import com.cloudbasepredictor.data.forecast.forecastAge
import com.cloudbasepredictor.data.forecast.isForecastTooOld
import com.cloudbasepredictor.data.forecast.localDateAt
import com.cloudbasepredictor.data.forecast.nextLocalMidnightMillis
import com.cloudbasepredictor.data.forecast.withoutPastDays
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import androidx.compose.ui.tooling.preview.Preview

@Composable
fun WebForecastDestination(
    routeState: WebRouteState,
    repository: WebForecastRepository,
    preferences: WebPreferencesState,
    favoritePlaces: List<SavedPlace>,
    onRouteChanged: (WebRouteState) -> Unit,
    onForecastModelSelected: (ForecastModel) -> Unit,
    onSaveFavorite: (PlaceLocation, String) -> Unit,
    onDeleteFavorite: (PlaceLocation) -> Unit,
    onShareRequested: () -> Unit,
    initialTopAltitudeKm: Float?,
    onTopAltitudeChanged: (Float) -> Unit,
    mapPanel: WebForecastMapPanelSpace,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    val location = routeState.location
    val contentModifier = modifier.padding(bottom = mapPanel.height)
    if (location == null) {
        WebForecastNoLocation(
            onChooseLocation = {
                onRouteChanged(routeState.copy(destination = WebDestination.Map))
            },
            modifier = contentModifier,
        )
        return
    }

    val currentRoute by rememberUpdatedState(routeState)
    val openedAtMillis = remember(location.copy(name = null), routeState.dayIndex, routeState.selectedDate) {
        repository.now()
    }
    // Keyed by the point, not its name: renaming a favorite must not reload the forecast.
    val point = location.copy(name = null)
    val controller = remember(point, routeState.model, repository) {
        ForecastLoadController(
            fetch = { forceRefresh ->
                val result = repository.load(
                    location = location,
                    requestedModel = routeState.model,
                    forecastDays = routeState.model.availableForecastDays.coerceIn(1, MAX_WEB_FORECAST_DAYS),
                    forceRefresh = forceRefresh,
                )
                val now = repository.now()
                val shownData = result.hourlyData.withoutPastDays(now)
                val selectedDay = currentRoute.withSelectedDate(shownData.localDateAt(now)).dayIndex.coerceIn(
                    0, shownData.dailyForecasts.lastIndex.coerceAtLeast(0),
                )
                if (!shownData.hasRequiredForecastInputs(selectedDay, currentRoute.hour)) {
                    throw IncompleteForecastDataException()
                }
                result
            },
            refreshAtMillis = { result, _ -> result.expiresAtMillis },
            nowMillis = repository::now,
            readSaved = { repository.savedForecast(location, routeState.model) },
        )
    }
    val loadState by controller.state.collectAsState()
    val scope = key(controller) { rememberCoroutineScope() }
    LaunchedEffect(controller) { controller.load() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(controller, lifecycle) {
        // A hidden tab makes no requests; it catches up when it is shown again.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { controller.runAutoRefresh() }
    }
    val result = loadState.value
    val snackbarHostState = remember(controller) { SnackbarHostState() }

    when {
        result == null && loadState.failed -> WebForecastError(
            message = strings.forecastErrors.messageFor(loadState.error),
            onRetry = { scope.launch { controller.refresh() } },
            modifier = contentModifier,
        )
        result == null -> WebForecastLoading(location, contentModifier)
        else -> {
            var visibleTopAltitudeKm by remember(point, routeState.model) {
                mutableFloatStateOf(initialTopAltitudeKm ?: DEFAULT_VISIBLE_TOP_ALTITUDE_KM)
            }
            val nowMillis by remember(result) { repository.clockFor(result) }.collectAsState(repository.now())
            val datedRoute = remember(result, nowMillis, routeState) {
                routeState.withSelectedDate(
                    todayWhenOpened = result.hourlyData.localDateAt(openedAtMillis),
                    today = result.hourlyData.localDateAt(nowMillis),
                )
            }
            LaunchedEffect(datedRoute) {
                if (datedRoute != currentRoute) onRouteChanged(datedRoute)
            }
            val readyState = remember(
                result,
                nowMillis,
                loadState.error,
                datedRoute,
                visibleTopAltitudeKm,
                preferences.unitPreset,
                preferences.mapLayer,
                favoritePlaces,
                strings.forecast,
            ) {
                try {
                    buildWebForecastReadyState(
                        WebForecastPresentationInput(
                            location = location,
                            requestedModel = routeState.model,
                            result = result,
                            mode = datedRoute.mode,
                            dayIndex = datedRoute.dayIndex,
                            hour = datedRoute.hour,
                            visibleTopAltitudeKm = visibleTopAltitudeKm,
                            unitPreset = preferences.unitPreset,
                            mapLayer = preferences.mapLayer,
                            favoritePlaces = favoritePlaces,
                            forecastStrings = strings.forecast,
                            nowMillis = nowMillis,
                            refreshError = loadState.error,
                        ),
                    )
                } catch (_: IncompleteForecastDataException) {
                    null
                }
            }
            if (readyState == null) {
                if (loadState.isLoading) {
                    WebForecastLoading(location, contentModifier)
                } else {
                    WebForecastError(
                        message = strings.forecastErrors.messageFor(loadState.error),
                        onRetry = { scope.launch { controller.refresh() } },
                        modifier = contentModifier,
                    )
                }
                return
            }
            // The age moves on every minute without preparing the charts again.
            val age by remember(result) {
                forecastClock(repository::now) { now -> now + AGE_UPDATE_MILLIS }
                    .map { now -> forecastAge(result.fetchedAtMillis, now) }
            }.collectAsState(forecastAge(result.fetchedAtMillis, repository.now()))
            val currentId = SavedPlace.fromCoordinates(location.latitude, location.longitude).id
            val isFavorite = favoritePlaces.any { it.id == currentId }
            WebForecastReadyContent(
                routeState = datedRoute,
                uiState = readyState.copy(age = age),
                fromCache = result.fromCache,
                snackbarHostState = snackbarHostState,
                isRefreshing = loadState.isLoading,
                isFavorite = isFavorite,
                onRouteChanged = onRouteChanged,
                onForecastModelSelected = onForecastModelSelected,
                onSaveFavorite = { name -> onSaveFavorite(location, name) },
                onDeleteFavorite = { onDeleteFavorite(location) },
                onShareRequested = onShareRequested,
                onRefreshRequested = {
                    scope.launch {
                        controller.refresh()?.let { snackbarHostState.showLatest(strings.refreshMessageFor(it)) }
                    }
                },
                onVisibleTopAltitudeChanged = {
                    visibleTopAltitudeKm = it
                    onTopAltitudeChanged(it)
                },
                currentTopAltitudeKm = { visibleTopAltitudeKm },
                onJumpToFavorite = { place ->
                    onRouteChanged(
                        routeState.copy(
                            location = PlaceLocation(place.latitude, place.longitude, place.name),
                        ),
                    )
                },
                otherFavorites = favoritePlaces.filterNot { it.id == currentId },
                mapPanel = mapPanel,
                modifier = modifier,
            )
        }
    }
}

@Suppress("LongMethod")
@Composable
private fun WebForecastReadyContent(
    routeState: WebRouteState,
    uiState: ForecastReadyUiState,
    fromCache: Boolean,
    snackbarHostState: SnackbarHostState,
    isRefreshing: Boolean,
    isFavorite: Boolean,
    onRouteChanged: (WebRouteState) -> Unit,
    onForecastModelSelected: (ForecastModel) -> Unit,
    onSaveFavorite: (String) -> Unit,
    onDeleteFavorite: () -> Unit,
    onShareRequested: () -> Unit,
    onRefreshRequested: () -> Unit,
    onVisibleTopAltitudeChanged: (Float) -> Unit,
    currentTopAltitudeKm: () -> Float,
    onJumpToFavorite: (SavedPlace) -> Unit,
    otherFavorites: List<SavedPlace>,
    mapPanel: WebForecastMapPanelSpace,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    var showModelSheet by remember(routeState.location) { mutableStateOf(false) }
    var showSaveDialog by remember(routeState.location) { mutableStateOf(false) }
    var showHelp by remember { mutableStateOf(false) }
    var visibleDayCount by remember(uiState.dayChips.size) {
        mutableIntStateOf(INITIAL_VISIBLE_DAY_CHIPS)
    }
    // Keep the selected day visible even when it is beyond the progressive window (e.g. deep links).
    val shownDayCount = maxOf(visibleDayCount, uiState.selectedDayIndex + 1)
        .coerceAtMost(uiState.dayChips.size)

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            // Cap and center the content on wide desktop screens so the header actions no longer
            // drift to the far edge and the chart stops stretching edge-to-edge. Mirrors the
            // Settings/About destinations (DestinationMaxWidth / ContentMaxWidth); a no-op on
            // phone-width viewports where the available width is already below the cap.
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = ForecastContentMaxWidth)
                .fillMaxSize()
                .padding(bottom = mapPanel.height)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ForecastHeader(
                title = uiState.selectedPlace?.name ?: strings.navForecast,
                subtitle = buildString {
                    append(uiState.resolvedModel?.displayName ?: uiState.selectedModel.displayName)
                    if (fromCache || uiState.isOutdated) append(" · ${strings.savedForecastSuffix}")
                },
                isFavorite = isFavorite,
                onEditFavorite = { showSaveDialog = true },
                isRefreshing = isRefreshing,
                onRefreshRequested = onRefreshRequested,
                onShareRequested = onShareRequested,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                WebForecastModePicker(
                    selectedMode = routeState.mode,
                    onModeSelected = { mode -> onRouteChanged(routeState.copy(mode = mode)) },
                )
                WebForecastHelpButton(onClick = { showHelp = true })
            }
            if (!mapPanel.hidesModelPill) {
                WebForecastModelPill(
                    selectedModel = routeState.model,
                    resolvedModel = uiState.resolvedModel,
                    onClick = { showModelSheet = true },
                )
            }
            ScrollableChipRow {
                uiState.dayChips.take(shownDayCount).forEachIndexed { index, day ->
                    val isSelected = index == uiState.selectedDayIndex
                    val label = listOf(day.title, day.subtitle)
                        .distinct()
                        .joinToString(" ")
                    FilterChip(
                        selected = isSelected,
                        onClick = {
                            val date = day.date.takeIf { index > 0 }
                            onRouteChanged(routeState.copy(dayIndex = index, selectedDate = date))
                        },
                        label = { Text(label) },
                    )
                }
                if (shownDayCount < uiState.dayChips.size) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            visibleDayCount = (shownDayCount + DAY_CHIP_INCREMENT)
                                .coerceAtMost(uiState.dayChips.size)
                        },
                        label = { Text(strings.moreDays) },
                    )
                }
            }

            ForecastChart(
                mode = routeState.mode,
                uiState = uiState,
                onVisibleTopAltitudeChange = onVisibleTopAltitudeChanged,
                currentTopAltitudeKm = currentTopAltitudeKm,
                onHourChanged = { hour -> onRouteChanged(routeState.copy(hour = hour)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            )
            // The summary makes room for the chart while the map is open; the attribution always stays.
            WebForecastCaption(uiState = uiState, showSummary = !mapPanel.isMapOpen)
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = mapPanel.height),
        )

        if (showModelSheet) {
            WebForecastModelSheet(
                selectedModel = routeState.model,
                onModelSelected = { model ->
                    onForecastModelSelected(model)
                    onRouteChanged(routeState.copy(model = model, dayIndex = 0, selectedDate = null))
                    visibleDayCount = INITIAL_VISIBLE_DAY_CHIPS
                },
                onDismiss = { showModelSheet = false },
            )
        }

        if (showSaveDialog) {
            WebSaveFavoriteDialog(
                currentName = favoriteDialogInitialName(uiState.selectedPlace),
                isFavorite = isFavorite,
                otherFavorites = otherFavorites,
                onSave = onSaveFavorite,
                onDelete = onDeleteFavorite,
                onJumpToFavorite = onJumpToFavorite,
                onDismiss = { showSaveDialog = false },
            )
        }

        if (showHelp) {
            WebForecastHelpDialog(uiState = uiState, onDismiss = { showHelp = false })
        }
    }
}

/** The summary, the data source and the age of the forecast; an outdated age is red and is spoken as such. */
@Composable
private fun WebForecastCaption(uiState: ForecastReadyUiState, showSummary: Boolean) {
    val strings = LocalWebStrings.current
    val outdatedStyle = SpanStyle(color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
    val text = buildAnnotatedString {
        if (showSummary) append("${uiState.forecastText} · ")
        append(strings.forecastDataAttribution)
        uiState.age?.let { age ->
            append(" · ")
            // The age stays on one line.
            val ageText = strings.forecastAge.text(age).replace(' ', '\u00A0')
            withStyle(if (uiState.isOutdated) outdatedStyle else SpanStyle()) { append(ageText) }
        }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        // Always set: the browser keeps the last description when a later one is left out.
        modifier = Modifier.semantics {
            contentDescription = if (uiState.isOutdated) "${strings.forecastAge.outdated}. $text" else text.text
        },
    )
}

@Composable
private fun ForecastHeader(
    title: String,
    subtitle: String,
    isFavorite: Boolean,
    onEditFavorite: () -> Unit,
    isRefreshing: Boolean,
    onRefreshRequested: () -> Unit,
    onShareRequested: () -> Unit,
) {
    val strings = LocalWebStrings.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val compactActions = maxWidth < COMPACT_FORECAST_ACTIONS_MAX_WIDTH
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier
                        .clickable(onClick = onEditFavorite)
                        .semantics {
                            heading()
                            contentDescription = strings.editFavoriteContentDescription.replace("%s", title)
                        },
                )
                Text(
                    text = subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ForecastHeaderActions(
                compact = compactActions,
                isRefreshing = isRefreshing,
                isFavorite = isFavorite,
                onRefreshRequested = onRefreshRequested,
                onShareRequested = onShareRequested,
                onEditFavorite = onEditFavorite,
            )
        }
    }
}

@Composable
private fun ForecastHeaderActions(
    compact: Boolean,
    isRefreshing: Boolean,
    isFavorite: Boolean,
    onRefreshRequested: () -> Unit,
    onShareRequested: () -> Unit,
    onEditFavorite: () -> Unit,
) {
    val strings = LocalWebStrings.current
    if (compact) {
        IconButton(
            onClick = onRefreshRequested,
            enabled = !isRefreshing,
            modifier = Modifier.semantics {
                contentDescription = strings.actionRefresh
            },
        ) {
            if (isRefreshing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(imageVector = Icons.Outlined.Refresh, contentDescription = null)
            }
        }
        IconButton(onClick = onShareRequested) {
            Icon(imageVector = Icons.Outlined.ContentCopy, contentDescription = strings.copyLink)
        }
        IconButton(onClick = onEditFavorite) {
            Icon(
                imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                contentDescription = if (isFavorite) strings.editFavorite else strings.saveFavorite,
            )
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onRefreshRequested, enabled = !isRefreshing) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(strings.actionRefresh)
            }
            OutlinedButton(onClick = onShareRequested) { Text(strings.copyLink) }
            OutlinedButton(onClick = onEditFavorite) {
                Text(if (isFavorite) strings.editFavorite else strings.saveFavorite)
            }
        }
    }
}

@Composable
private fun ForecastChart(
    mode: ForecastMode,
    uiState: ForecastReadyUiState,
    onVisibleTopAltitudeChange: (Float) -> Unit,
    currentTopAltitudeKm: () -> Float,
    onHourChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    // The cloud view has no altitude axis and scrolls with the wheel instead.
    val wheelZoom = if (mode == ForecastMode.CLOUD) {
        Modifier
    } else {
        Modifier.forecastWheelZoom(currentTopAltitudeKm, onVisibleTopAltitudeChange)
    }
    Box(modifier = modifier.then(wheelZoom)) {
        when (mode) {
            ForecastMode.THERMIC -> ThermicForecastView(
                uiState = uiState,
                onVisibleTopAltitudeChange = onVisibleTopAltitudeChange,
                noThermalsMessage = strings.noThermalsMessage,
                modifier = Modifier.fillMaxSize(),
            )
            ForecastMode.STUVE -> StuveForecastView(
                uiState = uiState,
                onVisibleTopAltitudeChange = onVisibleTopAltitudeChange,
                onStuveHourChanged = onHourChanged,
                modifier = Modifier.fillMaxSize(),
            )
            ForecastMode.WIND -> WindForecastView(
                uiState = uiState,
                onVisibleTopAltitudeChange = onVisibleTopAltitudeChange,
                modifier = Modifier.fillMaxSize(),
            )
            ForecastMode.CLOUD -> CloudForecastView(
                uiState = uiState,
                onVisibleTopAltitudeChange = onVisibleTopAltitudeChange,
                topOverlayClearance = 0.dp,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

private const val INITIAL_VISIBLE_DAY_CHIPS = 5
private const val DAY_CHIP_INCREMENT = 2
private val COMPACT_FORECAST_ACTIONS_MAX_WIDTH = 600.dp

// Shared with the Settings/About destinations (DestinationMaxWidth / ContentMaxWidth) so every web
// screen caps and centers its content at the same width on wide desktop displays.
private val ForecastContentMaxWidth = 1_080.dp

@Composable
private fun ScrollableChipRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = { content() },
    )
}

@Composable
private fun WebForecastNoLocation(
    onChooseLocation: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    CenteredMessage(modifier) {
        Text(strings.chooseLocationPrompt)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onChooseLocation) { Text(strings.openMap) }
    }
}

@Composable
private fun WebForecastLoading(
    location: PlaceLocation,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    CenteredMessage(modifier) {
        CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text(strings.loadingForecastFor.replace("%s", location.name ?: strings.selectedLocationFallback))
    }
}

@Composable
private fun WebForecastError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalWebStrings.current
    CenteredMessage(modifier) {
        Text(message, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Button(onClick = onRetry) { Text(strings.actionRetry) }
    }
}

@Composable
private fun CenteredMessage(
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        content = { content() },
    )
}

internal val ForecastMode.webLabel: String
    get() = when (this) {
        ForecastMode.THERMIC -> "Thermic"
        ForecastMode.STUVE -> "Stüve"
        ForecastMode.WIND -> "Wind"
        ForecastMode.CLOUD -> "Cloud"
    }

/** The time, emitted again when the date at the location or the freshness of [result] changes. */
private fun WebForecastRepository.clockFor(result: WebForecastResult): Flow<Long> =
    forecastClock(::now) { now ->
        val tooOldAtMillis = result.fetchedAtMillis + FORECAST_CACHE_RETENTION_MILLIS + 1
        listOf(result.expiresAtMillis, tooOldAtMillis, result.hourlyData.nextLocalMidnightMillis(now))
            .filter { it > now }.min()
    }.distinctUntilChangedBy { now ->
        Triple(
            result.hourlyData.localDateAt(now),
            now >= result.expiresAtMillis,
            isForecastTooOld(result.fetchedAtMillis, now),
        )
    }

private suspend fun SnackbarHostState.showLatest(message: String) {
    currentSnackbarData?.dismiss()
    showSnackbar(message)
}

private fun WebStrings.refreshMessageFor(error: ForecastLoadError): String =
    if (error == ForecastLoadError.Offline) couldNotRefreshOffline else couldNotRefresh

/** A forecast that cannot be drawn without a load error has gaps in its data. */
private fun WebForecastErrorStrings.messageFor(error: ForecastLoadError?): String = when (error) {
    ForecastLoadError.Offline -> offline
    ForecastLoadError.Timeout -> timeout
    is ForecastLoadError.RateLimited -> rateLimited
    is ForecastLoadError.ServerError -> server
    ForecastLoadError.ModelUnavailable -> modelUnavailable
    ForecastLoadError.InvalidData, null -> invalidData
}

private const val MAX_WEB_FORECAST_DAYS = 14
private const val AGE_UPDATE_MILLIS = 60_000L
private const val DEFAULT_VISIBLE_TOP_ALTITUDE_KM = 4f

@Preview(name = "Web forecast", showBackground = true, widthDp = 1024, heightDp = 760)
@Composable
private fun WebForecastReadyContentPreview() {
    ForecastPreviewTheme {
        WebForecastReadyContent(
            routeState = WebPreviewData.forecastRoute,
            uiState = ForecastPreviewData.readyState,
            fromCache = false,
            snackbarHostState = SnackbarHostState(),
            isRefreshing = false,
            isFavorite = true,
            onRouteChanged = {},
            onForecastModelSelected = {},
            onSaveFavorite = {},
            onDeleteFavorite = {},
            onShareRequested = {},
            onRefreshRequested = {},
            onVisibleTopAltitudeChanged = {},
            currentTopAltitudeKm = { DEFAULT_VISIBLE_TOP_ALTITUDE_KM },
            onJumpToFavorite = {},
            otherFavorites = emptyList(),
            mapPanel = WebForecastMapPanelSpace(),
        )
    }
}

@Preview(name = "Web forecast caption", showBackground = true, widthDp = 360)
@Composable
private fun WebForecastCaptionPreview() {
    ForecastPreviewTheme {
        Column {
            WebForecastCaption(uiState = ForecastPreviewData.readyState, showSummary = true)
            WebForecastCaption(uiState = ForecastPreviewData.outdatedState, showSummary = false)
        }
    }
}
