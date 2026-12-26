@file:Suppress("FunctionNaming", "LongParameterList", "TooManyFunctions")

package com.cloudbasepredictor.ui.places

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.NearMe
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.data.forecast.ForecastLoadError
import com.cloudbasepredictor.data.forecast.forecastAge
import com.cloudbasepredictor.data.places.DayKind
import com.cloudbasepredictor.data.places.DaySummary
import com.cloudbasepredictor.data.places.GoodHour
import com.cloudbasepredictor.data.places.NoFlyingReason
import com.cloudbasepredictor.data.places.SUMMARY_FIRST_HOUR
import com.cloudbasepredictor.data.places.SUMMARY_LAST_HOUR
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.data.units.DisplayUnits
import com.cloudbasepredictor.data.units.UnitPreset
import com.cloudbasepredictor.data.units.convertWindSpeedKmh
import com.cloudbasepredictor.data.units.formatAltitudeMeters
import com.cloudbasepredictor.data.units.resolveDisplayUnits
import com.cloudbasepredictor.model.PlaceLocation
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.preview.PlacesOverviewPreviewData
import com.cloudbasepredictor.ui.screens.forecast.ForecastDayChipUiModel
import com.cloudbasepredictor.ui.screens.forecast.ForecastTestTags
import com.cloudbasepredictor.ui.screens.forecast.fittingFontSize
import com.cloudbasepredictor.ui.screens.forecast.thermicStrengthColor
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.roundToInt

/**
 * The list of places: a row per place, a column per day. A cell shows the hours of usable thermals from
 * [SUMMARY_FIRST_HOUR] to [SUMMARY_LAST_HOUR] in the colours of the thermic chart, and how high they reach above
 * the place, or why the day has none; a solid frame marks a full day, a dashed one a short day. A forecast that is
 * out of date is drawn in outlines. A tap on a cell opens the place on that day, a tap on the name the place;
 * the button beside the name, or a long press on it, opens the actions of the place with [onPlaceActions].
 */
@Composable
fun PlacesOverviewList(
    strings: PlacesOverviewStrings,
    formatAge: (ForecastAge) -> String,
    /** What a failed download says at its place, as on the forecast screen. */
    errorText: (ForecastLoadError) -> String,
    rows: PlacesOverviewRows,
    days: List<ForecastDayChipUiModel>,
    selectedDate: String?,
    modelName: String,
    units: DisplayUnits,
    nowMillis: Long,
    onDaySelected: (SavedPlace, String) -> Unit,
    onPlaceSelected: (SavedPlace) -> Unit,
    onLoad: (SavedPlace) -> Unit,
    modifier: Modifier = Modifier,
    /** Opens the actions of a place: open, rename, share and delete. Without it the rows have no button. */
    onPlaceActions: ((SavedPlace) -> Unit)? = null,
    /** Shares all favorites; without it the header has no button. */
    onShareAll: (() -> Unit)? = null,
    /** Offers to order the favorites by their distance from the device; null while the device is unknown. */
    sortByDistance: PlacesSortChoice? = null,
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth().testTag(ForecastTestTags.PLACES_LIST)) {
        val actionsWidth = if (onPlaceActions != null) ACTIONS_WIDTH else 0.dp
        val columns = ((maxWidth - SIDE_PADDING * 2 - MIN_NAME_WIDTH - actionsWidth) / (CELL_WIDTH + CELL_GAP)).toInt()
            .coerceIn(1, MAX_DAY_COLUMNS)
        val shownDays = days.take(columns)
        // One size for every reason in the list, so a long one such as "ветер 38" stands as large as "дождь".
        val reasons = (rows.near + rows.farther).flatMap { row ->
            val byDate = row.entry.forecast?.summary?.days?.associateBy(DaySummary::date).orEmpty()
            shownDays.mapNotNull { day -> byDate[day.date]?.takeIf { it.bestHeightM == null } }
                .map { cellValue(it, strings, units) }
        }.distinct()
        val reasonStyle = rememberFittedStyle(reasons, MaterialTheme.typography.labelSmall, VALUE_WIDTH)
        val context = CellContext(strings, units, nowMillis, formatAge, errorText, reasonStyle, rows.isFromDevice)
        Column(modifier = Modifier.padding(horizontal = SIDE_PADDING).padding(bottom = 12.dp)) {
            PlacesTitle(strings, modelName, onShareAll)
            if (sortByDistance != null) SortByDistanceChip(sortByDistance, strings.sortByDistanceFromYou)
            DayHeader(shownDays, selectedDate)
            val currentName = rows.near.firstOrNull { it.isCurrent }?.place?.name
            if (rows.near.isNotEmpty() && currentName != null) {
                SectionTitle(strings.nearSection.replace("%s", currentName))
                rows.near.forEach {
                    PlaceRow(
                        it, false, shownDays, selectedDate, context, onDaySelected, onPlaceSelected, onLoad,
                        onPlaceActions,
                    )
                }
            }
            if (rows.farther.isNotEmpty()) {
                // Farther from the place on screen; without one, as on the map, the favorites are just a list.
                when {
                    rows.isByDistanceFromDevice -> SectionTitle(strings.byDistanceFromYouSection)
                    currentName != null -> SectionTitle(strings.fartherSection)
                }
                rows.farther.forEach {
                    PlaceRow(
                        it, true, shownDays, selectedDate, context, onDaySelected, onPlaceSelected, onLoad,
                        onPlaceActions,
                    )
                }
            }
            if (rows.near.size + rows.farther.size <= 1) {
                Text(
                    text = strings.noFavorites,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
                )
            }
            Legend(strings, units)
        }
    }
}

/** What every cell needs to say what it shows. */
private class CellContext(
    val strings: PlacesOverviewStrings,
    val units: DisplayUnits,
    val nowMillis: Long,
    val formatAge: (ForecastAge) -> String,
    val errorText: (ForecastLoadError) -> String,
    /** The style of the reasons without good hours, the same in all cells. */
    val reasonStyle: TextStyle,
    /** The distances are measured from the device. */
    val isFromDevice: Boolean = false,
)

@Composable
private fun SortByDistanceChip(choice: PlacesSortChoice, label: String) {
    FilterChip(
        selected = choice.isSelected,
        onClick = { choice.onChange(!choice.isSelected) },
        label = { Text(label, maxLines = 1) },
        leadingIcon = { Icon(Icons.Outlined.NearMe, contentDescription = null, modifier = Modifier.size(16.dp)) },
        modifier = Modifier.padding(horizontal = 4.dp).testTag(ForecastTestTags.PLACES_SORT_BY_DISTANCE),
    )
}

/** The choice of ordering the favorites by their distance from the device. */
class PlacesSortChoice(val isSelected: Boolean, val onChange: (Boolean) -> Unit)

/**
 * The choice of ordering the favorites by their distance from [device], kept while the list is open and when
 * the device turns; null while [device] is unknown. The list starts in its usual order.
 */
@Composable
fun rememberSortByDistance(device: PlaceLocation?): PlacesSortChoice? {
    var isSelected by rememberSaveable { mutableStateOf(false) }
    return device?.let { PlacesSortChoice(isSelected) { isSelected = it } }
}

@Composable
private fun PlacesTitle(strings: PlacesOverviewStrings, modelName: String, onShareAll: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = strings.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        Text(
            text = modelName,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (onShareAll != null) {
            TextButton(
                onClick = onShareAll,
                modifier = Modifier.padding(start = 4.dp).testTag(ForecastTestTags.PLACES_SHARE_ALL),
            ) {
                Icon(imageVector = Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(text = strings.shareAll, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun DayHeader(days: List<ForecastDayChipUiModel>, selectedDate: String?) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(34.dp),
        horizontalArrangement = Arrangement.spacedBy(CELL_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.weight(1f))
        days.forEach { day ->
            val isSelected = day.date == selectedDate
            val colors = MaterialTheme.colorScheme
            Column(
                modifier = Modifier
                    .semantics(mergeDescendants = true) { selected = isSelected }
                    .width(CELL_WIDTH)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) colors.secondaryContainer else Color.Transparent)
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val color = if (isSelected) colors.onSecondaryContainer else colors.onSurface
                // "Aujourd'hui" and "Сегодня" are wider than the column at the usual size.
                Text(
                    text = day.title,
                    style = rememberFittedStyle(listOf(day.title), MaterialTheme.typography.labelMedium, VALUE_WIDTH),
                    color = color,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = day.date.takeLast(2).trimStart('0'),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 3.dp).semantics { heading() },
    )
}

@Composable
private fun PlaceRow(
    row: PlacesOverviewRow,
    /** A farther place always tells how old its forecast is: it does not load by itself. */
    isFarther: Boolean,
    days: List<ForecastDayChipUiModel>,
    selectedDate: String?,
    context: CellContext,
    onDaySelected: (SavedPlace, String) -> Unit,
    onPlaceSelected: (SavedPlace) -> Unit,
    onLoad: (SavedPlace) -> Unit,
    onActions: ((SavedPlace) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val forecast = row.entry.forecast
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = ROW_HEIGHT)
            .clip(RoundedCornerShape(10.dp))
            .background(if (row.isCurrent) colors.primaryContainer else Color.Transparent)
            .padding(horizontal = 4.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(CELL_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PlaceNameAndActions(row, isFarther, context, onPlaceSelected, onActions, Modifier.weight(1f))
        val cellsWidth = CELL_WIDTH * days.size + CELL_GAP * (days.size - 1).coerceAtLeast(0)
        if (forecast == null && row.entry.isReading) {
            // Not read yet: a forecast may be saved, so nothing offers to load one.
            Spacer(Modifier.width(cellsWidth).height(CELL_HEIGHT))
        } else if (forecast == null) {
            LoadButton(
                label = context.strings.loadForecast,
                isLoading = row.entry.isLoading,
                onClick = { onLoad(row.place) },
                modifier = Modifier
                    .width(cellsWidth)
                    .testTag("${ForecastTestTags.PLACES_LOAD_PREFIX}${row.place.id}"),
            )
        } else {
            val byDate = forecast.summary.days.associateBy(DaySummary::date)
            // The days start today; a later day is out of date as late as the chart marks it.
            days.forEachIndexed { dayIndex, day ->
                DayCell(
                    place = row.place,
                    dayTitle = day.title,
                    summary = byDate[day.date],
                    isOld = forecast.isOutdated(context.nowMillis, dayIndex),
                    isSelected = day.date == selectedDate,
                    context = context,
                    onClick = { onDaySelected(row.place, day.date) },
                    modifier = Modifier.testTag("${ForecastTestTags.PLACES_CELL_PREFIX}${row.place.id}:${day.date}"),
                )
            }
        }
    }
}

/** The name of a place and, with [onActions], its "⋮" beside it; a long press on the name opens them too. */
@Composable
private fun PlaceNameAndActions(
    row: PlacesOverviewRow,
    isFarther: Boolean,
    context: CellContext,
    onPlaceSelected: (SavedPlace) -> Unit,
    onActions: ((SavedPlace) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val actionsLabel = context.strings.rowActions.replace("%s", row.place.name)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        PlaceName(
            row = row,
            isFarther = isFarther,
            context = context,
            onPlaceSelected = onPlaceSelected,
            onActions = onActions?.let { { it(row.place) } },
            actionsLabel = actionsLabel,
            modifier = Modifier.weight(1f),
        )
        if (onActions != null) {
            PlaceActionsButton(
                label = actionsLabel,
                tint = if (row.isCurrent) colors.onPrimaryContainer else colors.onSurfaceVariant,
                onClick = { onActions(row.place) },
                modifier = Modifier.testTag("${ForecastTestTags.PLACES_ACTIONS_PREFIX}${row.place.id}"),
            )
        }
    }
}

/** Under the name: the distance and, where it matters, how old the forecast is. */
private fun placeDetails(row: PlacesOverviewRow, isFarther: Boolean, context: CellContext): String {
    if (row.isCurrent) return context.strings.shownNow
    val forecast = row.entry.forecast
    return listOfNotNull(
        row.distanceMeters?.let { meters ->
            val distance = formatDistance(meters, context.units, context.strings)
            if (context.isFromDevice) context.strings.distanceFromYou.replace("%s", distance) else distance
        },
        forecast?.takeIf { isFarther || it.isOutdated(context.nowMillis) }
            ?.let { context.formatAge(forecastAge(it.fetchedAtMillis, context.nowMillis)) },
    ).joinToString(" · ")
}

@Composable
private fun PlaceName(
    row: PlacesOverviewRow,
    isFarther: Boolean,
    context: CellContext,
    onPlaceSelected: (SavedPlace) -> Unit,
    /** A long press: the actions of the place, named [actionsLabel]. */
    onActions: (() -> Unit)?,
    actionsLabel: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val contentColor = if (row.isCurrent) colors.onPrimaryContainer else colors.onSurface
    val forecast = row.entry.forecast
    val error = row.entry.error
    val details = placeDetails(row, isFarther, context)
    Column(
        modifier = modifier
            .heightIn(min = MIN_TOUCH)
            .clip(RoundedCornerShape(6.dp))
            .combinedClickable(role = Role.Button, onLongClickLabel = actionsLabel, onLongClick = onActions) {
                onPlaceSelected(row.place)
            }
            .padding(vertical = 4.dp),
    ) {
        Text(
            text = row.place.name,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (details.isNotEmpty()) {
                // Two lines beside the "⋮" of a narrow window, so that a farther place still tells its age.
                Text(
                    text = details,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (row.isCurrent) contentColor else colors.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            if (row.entry.isLoading && forecast != null) {
                CircularProgressIndicator(modifier = Modifier.padding(start = 4.dp).size(10.dp), strokeWidth = 1.5.dp)
            }
        }
        if (error != null && !row.entry.isLoading) {
            // A short reason, the same in every language; screen readers get the whole text of the forecast
            // screen. Also the wait that Open-Meteo asked for: a tap changes nothing until it is over.
            val full = context.errorText(error)
            Text(
                text = shortErrorText(error, context.strings),
                style = MaterialTheme.typography.labelSmall,
                color = colors.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { contentDescription = full },
            )
        }
    }
}

/** The "⋮" of a row: as tall as the row's touch target, narrow so that the days keep their columns. */
@Composable
private fun PlaceActionsButton(label: String, tint: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .width(ACTIONS_WIDTH)
            .height(MIN_TOUCH)
            .clip(RoundedCornerShape(6.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.MoreVert, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

/** What a row says of a failed download, kept short for the column of the names. */
internal fun shortErrorText(error: ForecastLoadError, strings: PlacesOverviewStrings): String = when (error) {
    ForecastLoadError.Offline, ForecastLoadError.Timeout -> strings.errorOffline
    is ForecastLoadError.RateLimited -> strings.errorRateLimited
    else -> strings.errorFailed
}

@Composable
private fun LoadButton(label: String, isLoading: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .height(MIN_TOUCH)
            .clip(RoundedCornerShape(8.dp))
            .dashedBorder(colors.outline, 8.dp)
            .clickable(enabled = !isLoading, role = Role.Button, onClick = onClick)
            // Named also while it loads, when it shows only the spinner.
            .semantics { contentDescription = label },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        } else {
            Icon(
                imageVector = Icons.Outlined.Refresh,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun DayCell(
    place: SavedPlace,
    dayTitle: String,
    summary: DaySummary?,
    isOld: Boolean,
    isSelected: Boolean,
    context: CellContext,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val kind = summary?.kind ?: DayKind.NONE
    val shape = RoundedCornerShape(8.dp)
    val value = summary?.let { cellValue(it, context.strings, context.units) }
    val description = cellDescription(place.name, dayTitle, value, kind, isOld, context.strings)
    val frame = when (kind) {
        DayKind.FULL -> Modifier
            .background(colors.surface)
            .border(BorderStroke(1.dp, if (isSelected) colors.outline else colors.outlineVariant), shape)
        DayKind.SHORT -> Modifier.dashedBorder(colors.outline, 8.dp)
        DayKind.NONE -> Modifier
    }
    Column(
        modifier = modifier
            .width(CELL_WIDTH)
            .height(CELL_HEIGHT)
            .clip(shape)
            .then(frame)
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                selected = isSelected
            },
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (summary == null) {
            Text("·", color = colors.outline, style = MaterialTheme.typography.titleMedium)
            return@Column
        }
        HoursBar(summary, isOld)
        val fontWeight = if (kind == DayKind.FULL && !isOld) FontWeight.Bold else FontWeight.Normal
        val style = MaterialTheme.typography.labelSmall.copy(fontWeight = fontWeight)
        // Smaller rather than cut where a language says it longer.
        val text = value.orEmpty()
        val fitted = rememberFittedStyle(listOf(text), style, VALUE_WIDTH)
        Text(
            text = text,
            style = if (summary.bestHeightM == null) context.reasonStyle else fitted,
            color = if (summary.goodHours.isEmpty() || isOld) colors.onSurfaceVariant else colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = VALUE_PADDING),
        )
    }
}

/**
 * [style], made smaller where one of [texts] does not fit [width] on one line: first without its letter spacing,
 * then in steps down to [MIN_VALUE_FONT_SIZE].
 */
@Composable
private fun rememberFittedStyle(texts: List<String>, style: TextStyle, width: Dp): TextStyle {
    val measurer = rememberTextMeasurer()
    val room = with(LocalDensity.current) { width.roundToPx() }
    return remember(measurer, texts, style, room) {
        fun fits(candidate: TextStyle) = texts.all {
            measurer.measure(it, candidate, softWrap = false, maxLines = 1).size.width <= room
        }
        if (fits(style)) return@remember style
        val tight = style.copy(letterSpacing = 0.sp)
        val size = fittingFontSize(
            maxSize = style.fontSize.value,
            minSize = MIN_VALUE_FONT_SIZE,
            step = VALUE_FONT_STEP,
        ) { fits(tight.copy(fontSize = it.sp)) }
        tight.copy(fontSize = size.sp)
    }
}

/** What a screen reader says of a cell: the place, the day, its value and its frame. */
private fun cellDescription(
    placeName: String,
    dayTitle: String,
    value: String?,
    kind: DayKind,
    isOld: Boolean,
    strings: PlacesOverviewStrings,
): String = listOfNotNull(
    placeName,
    dayTitle,
    value ?: strings.noForecast,
    when (kind) {
        DayKind.FULL -> strings.fullDay
        DayKind.SHORT -> strings.shortDay
        DayKind.NONE -> null
    },
    strings.legendSavedEarlier.takeIf { isOld },
).joinToString(", ")

/** The height above the place, or the reason without good hours. */
private fun cellValue(summary: DaySummary, strings: PlacesOverviewStrings, units: DisplayUnits): String {
    val height = summary.bestHeightM
    if (height != null) return formatAltitudeMeters(height.toFloat(), units)
    return when (summary.reason) {
        NoFlyingReason.RAIN -> strings.reasonRain
        NoFlyingReason.WIND -> strings.reasonWind.replace(
            "%s",
            summary.windKmh?.let { convertWindSpeedKmh(it.toFloat(), units.windSpeed).roundToInt().toString() }
                .orEmpty(),
        ).trim()
        NoFlyingReason.LOW, null -> strings.reasonLow
        NoFlyingReason.WEAK -> strings.reasonWeak
    }
}

/** The hours from [SUMMARY_FIRST_HOUR] to [SUMMARY_LAST_HOUR] on a track, the good ones in their colour. */
@Composable
private fun HoursBar(summary: DaySummary, isOld: Boolean, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.outline.copy(alpha = TRACK_ALPHA)
    val hollow = MaterialTheme.colorScheme.surfaceContainerLow
    Canvas(modifier = modifier.size(width = BAR_WIDTH, height = BAR_HEIGHT)) {
        val trackHeight = size.height * TRACK_SHARE
        drawRoundRect(
            color = track,
            topLeft = Offset(0f, (size.height - trackHeight) / 2f),
            size = Size(size.width, trackHeight),
            cornerRadius = CornerRadius(trackHeight / 2f),
        )
        val hourWidth = size.width / HOURS
        hourRuns(summary.goodHours).forEach { run ->
            val left = (run.first().hour - SUMMARY_FIRST_HOUR) * hourWidth
            val width = run.size * hourWidth
            if (isOld) {
                drawHour(left, width, thermicStrengthColor(run.maxOf { it.climbMps }), hollow)
            } else {
                // One bar per run of hours, each hour in the colour of its climb.
                val bar = Path().apply {
                    addRoundRect(RoundRect(left, 0f, left + width, size.height, CornerRadius(2.dp.toPx())))
                }
                clipPath(bar) {
                    run.forEach { good ->
                        val hourLeft = (good.hour - SUMMARY_FIRST_HOUR) * hourWidth
                        val color = thermicStrengthColor(good.climbMps)
                        drawRect(color, Offset(hourLeft, 0f), Size(hourWidth, size.height))
                    }
                }
            }
        }
    }
}

/** The good hours in runs of hours that follow each other. */
private fun hourRuns(hours: List<GoodHour>): List<List<GoodHour>> =
    hours.sortedBy(GoodHour::hour).fold(mutableListOf<MutableList<GoodHour>>()) { runs, good ->
        val last = runs.lastOrNull()
        if (last != null && last.last().hour == good.hour - 1) last += good else runs += mutableListOf(good)
        runs
    }

private fun DrawScope.drawHour(left: Float, width: Float, color: Color, hollow: Color?) {
    val radius = CornerRadius(2.dp.toPx())
    if (hollow == null) {
        drawRoundRect(color, Offset(left, 0f), Size(width, size.height), radius)
    } else {
        val stroke = 1.4.dp.toPx()
        drawRoundRect(hollow, Offset(left, 0f), Size(width, size.height), radius)
        drawRoundRect(
            color = color,
            topLeft = Offset(left + stroke / 2f, stroke / 2f),
            size = Size(width - stroke, size.height - stroke),
            cornerRadius = radius,
            style = Stroke(stroke),
        )
    }
}

@Composable
private fun Legend(strings: PlacesOverviewStrings, units: DisplayUnits) {
    val colors = MaterialTheme.colorScheme
    val good = thermicStrengthColor(LEGEND_CLIMB_MPS)
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        LegendItem(strings.legendThermals) {
            Canvas(Modifier.size(width = 26.dp, height = BAR_HEIGHT)) {
                val trackHeight = size.height * TRACK_SHARE
                drawRoundRect(
                    colors.outline.copy(alpha = TRACK_ALPHA),
                    Offset(0f, (size.height - trackHeight) / 2f),
                    Size(size.width, trackHeight),
                    CornerRadius(trackHeight / 2f),
                )
                drawHour(size.width * LEGEND_HOURS_START, size.width / 2f, good, hollow = null)
            }
        }
        LegendItem(strings.legendHeight.replace("%s", formatAltitudeMeters(LEGEND_HEIGHT_M, units))) {}
        LegendItem(strings.legendSavedEarlier) {
            Canvas(Modifier.size(width = 20.dp, height = BAR_HEIGHT)) {
                drawHour(size.width * LEGEND_HOURS_START, size.width / 2f, good, hollow = colors.surfaceContainerLow)
            }
        }
    }
}

@Composable
private fun LegendItem(text: String, sample: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        sample()
        Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun Modifier.dashedBorder(color: Color, radius: Dp): Modifier = drawBehind {
    val stroke = 1.dp.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(stroke / 2f, stroke / 2f),
        size = Size(size.width - stroke, size.height - stroke),
        cornerRadius = CornerRadius(radius.toPx()),
        style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}

/** Whole kilometres, or miles where heights are in feet. */
private fun formatDistance(meters: Double, units: DisplayUnits, strings: PlacesOverviewStrings): String =
    if (units.altitude == AltitudeUnit.FEET) {
        strings.distanceMiles.replace("%s", (meters / METERS_PER_MILE).roundToInt().toString())
    } else {
        strings.distanceKm.replace("%s", (meters / METERS_PER_KM).roundToInt().toString())
    }

/** At most a week fits beside the names. */
private const val MAX_DAY_COLUMNS = 7
private const val HOURS = SUMMARY_LAST_HOUR - SUMMARY_FIRST_HOUR + 1
private const val TRACK_SHARE = 0.55f
private const val TRACK_ALPHA = 0.42f
private const val LEGEND_CLIMB_MPS = 2.2f

/** Where the coloured hours of a legend sample start, as a share of its width. */
private const val LEGEND_HOURS_START = 0.25f
private const val LEGEND_HEIGHT_M = 1300f
private const val METERS_PER_KM = 1000.0
private const val METERS_PER_MILE = 1609.344
private val SIDE_PADDING = 12.dp
private val MIN_NAME_WIDTH = 92.dp
private val ACTIONS_WIDTH = 32.dp
private val CELL_WIDTH = 48.dp
private val CELL_HEIGHT = 48.dp
private val MIN_TOUCH = 48.dp
private val CELL_GAP = 4.dp
private val ROW_HEIGHT = 54.dp
private val BAR_WIDTH = 40.dp
private val BAR_HEIGHT = 9.dp
private val VALUE_PADDING = 2.dp
private val VALUE_WIDTH = CELL_WIDTH - VALUE_PADDING * 2
private const val MIN_VALUE_FONT_SIZE = 8f
private const val VALUE_FONT_STEP = 0.5f

@Composable
private fun PreviewList() {
    val data = PlacesOverviewPreviewData
    PlacesOverviewList(
        strings = data.strings,
        formatAge = data::age,
        errorText = data::errorText,
        rows = buildPlacesOverviewRows(data.brauneck, data.favoritePlaces, data.state),
        days = data.dayChips,
        selectedDate = data.dayChips[1].date,
        modelName = data.state.model?.displayName.orEmpty(),
        units = UnitPreset.METRIC_KMH.resolveDisplayUnits(),
        nowMillis = data.nowMillis,
        onDaySelected = { _, _ -> },
        onPlaceSelected = {},
        onLoad = {},
        onPlaceActions = {},
        onShareAll = {},
    )
}

@Preview(name = "Places, phone", showBackground = true, widthDp = 400)
@Composable
private fun PlacesOverviewListPreview() {
    CloudbasePredictorTheme {
        PreviewList()
    }
}

@Preview(name = "Places, phone, dark", showBackground = true, widthDp = 400)
@Composable
private fun PlacesOverviewListDarkPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        Box(Modifier.background(MaterialTheme.colorScheme.surface)) { PreviewList() }
    }
}

@Preview(name = "Places, wide", showBackground = true, widthDp = 560)
@Composable
private fun PlacesOverviewListWidePreview() {
    CloudbasePredictorTheme {
        PreviewList()
    }
}
