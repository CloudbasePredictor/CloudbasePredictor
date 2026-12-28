@file:Suppress("FunctionNaming", "LongParameterList", "TooManyFunctions")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The selected model as a button, and tight under it the data source with its link; the age follows in
 * red on a line of its own when the forecast is outdated. The whole block, apart from the link, opens the
 * model list. It is [width] wide, as [forecastModelBlockWidth] measured it; the caption is never wider.
 */
@Composable
internal fun ForecastModelBlock(
    strings: ForecastScreenStrings,
    selectedModel: ForecastModel,
    resolvedModel: ForecastModel?,
    label: ForecastModelLabel,
    showsBy: Boolean,
    age: ForecastAge?,
    isOutdated: Boolean,
    onClick: () -> Unit,
    width: Dp,
    modifier: Modifier = Modifier,
    captionScales: Boolean = true,
) {
    val names = modelNames(selectedModel, resolvedModel, label)
    val shownName = names.first()
    val fullName = if (names.size > 1 && resolvedModel != null) {
        "${selectedModel.displayName}. ${strings.fellBackTo(resolvedModel.displayName)}"
    } else {
        modelNames(selectedModel, resolvedModel, ForecastModelLabel.FULL).first()
    }
    // The short code is spoken in full, and not read again after that name; the platform may name the button.
    val screenReaderName = strings.modelButtonName(fullName) ?: fullName.takeIf { it != shownName }
    val shownNameSemantics = if (screenReaderName != null) Modifier.clearAndSetSemantics {} else Modifier

    Column(
        modifier = modifier
            .width(width)
            .heightIn(min = MODEL_BLOCK_MIN_HEIGHT)
            .testTag(ForecastTestTags.MODEL_SELECTOR_BUTTON).keepsFocus(FocusKey.MODEL)
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { screenReaderName?.let { contentDescription = it } },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        ModelButtonFace(names, label, shownNameSemantics)
        ForecastCaption(
            strings = strings,
            showsBy = showsBy,
            age = age,
            isOutdated = isOutdated,
            scales = captionScales,
        )
    }
}

/** What the model button shows: [names] as [label] allows, one model or the chosen and the answering one. */
@Composable
private fun ModelButtonFace(names: List<String>, label: ForecastModelLabel, nameSemantics: Modifier) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = MODEL_BUTTON_HEIGHT)
            .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape)
            .padding(start = MODEL_BUTTON_START_PADDING, end = MODEL_BUTTON_END_PADDING),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val contentColor = MaterialTheme.colorScheme.onSecondaryContainer
        if (label == ForecastModelLabel.FULL) {
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(MODEL_ICON_SIZE),
            )
            Spacer(modifier = Modifier.width(MODEL_ICON_GAP))
        }
        val style = modelButtonTextStyle()
        if (names.size > 1) {
            TwoModelNames(names, label, contentColor, Modifier.weight(1f, fill = false))
        } else {
            Text(
                text = names.first(),
                style = style,
                color = contentColor,
                maxLines = 1,
                // On the narrowest screens with the largest fonts the code shrinks rather than being cut.
                autoSize = TextAutoSize.StepBased(minFontSize = MIN_MODEL_FONT_SIZE, maxFontSize = style.fontSize),
                modifier = Modifier.weight(1f, fill = false).then(nameSemantics),
            )
        }
        Icon(
            imageVector = Icons.Outlined.ArrowDropDown,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(MODEL_ICON_SIZE),
        )
    }
}

/**
 * The chosen model and the one that answered in its place, with an arrow between them: an icon, for the font of the
 * web has no arrow. They shrink rather than being cut where the largest fonts leave them no room.
 */
@Composable
private fun TwoModelNames(names: List<String>, label: ForecastModelLabel, color: Color, modifier: Modifier = Modifier) {
    val fullStyle = twoModelsTextStyle(label, modelButtonTextStyle())
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    BoxWithConstraints(
        modifier = modifier.clearAndSetSemantics { testTag = ForecastTestTags.MODEL_NAMES },
        contentAlignment = Alignment.Center,
    ) {
        val room = constraints.maxWidth
        val fontSize = remember(measurer, density, names, label, fullStyle, room) {
            fittingFontSize(
                maxSize = fullStyle.fontSize.value,
                minSize = MIN_MODEL_FONT_SIZE.value / density.fontScale,
                step = MODEL_FONT_SIZE_STEP / density.fontScale,
            ) { size ->
                val style = fullStyle.copy(fontSize = size.sp)
                val arrow = with(density) { size.sp.toDp().roundToPx() }.toFloat()
                modelNamesWidth(names, label, arrow) {
                    measurer.measure(it, style, softWrap = false, maxLines = 1).size.width.toFloat()
                } <= room
            }.sp
        }
        val style = fullStyle.copy(fontSize = fontSize)
        val arrow = @Composable {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(with(density) { fontSize.toDp() }),
            )
        }
        val name = @Composable { text: String ->
            Text(text = text, style = style, color = color, softWrap = false, maxLines = 1)
        }
        if (label == ForecastModelLabel.STACKED) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                name(names.first())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    arrow()
                    name(names.last())
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                name(names.first())
                arrow()
                name(names.last())
            }
        }
    }
}

/**
 * The text of the model button as [label] allows: the selected model, with the one that Best Effort chose. When
 * another model answered than the chosen one, for example outside its area, the codes of both.
 */
internal fun modelNames(
    selectedModel: ForecastModel,
    resolvedModel: ForecastModel?,
    label: ForecastModelLabel,
): List<String> = when {
    selectedModel != ForecastModel.BEST_MATCH && resolvedModel != null && resolvedModel != selectedModel ->
        listOf(selectedModel.shortName, resolvedModel.shortName)
    label != ForecastModelLabel.FULL -> listOf(selectedModel.shortName)
    selectedModel == ForecastModel.BEST_MATCH && resolvedModel != null && resolvedModel != ForecastModel.BEST_MATCH ->
        listOf("${selectedModel.displayName} (${resolvedModel.displayName})")
    else -> listOf(selectedModel.displayName)
}

/** The width of [names] on the button, the second one after an arrow [arrow] wide. */
internal fun modelNamesWidth(
    names: List<String>,
    label: ForecastModelLabel,
    arrow: Float,
    width: (String) -> Float,
): Float {
    val first = width(names.first())
    val second = names.getOrNull(1)?.let { arrow + width(it) } ?: 0f
    return if (label == ForecastModelLabel.STACKED) maxOf(first, second) else first + second
}

/** Two lines of names are a little smaller, so that the button stays as low as with one. */
internal fun twoModelsTextStyle(label: ForecastModelLabel, buttonStyle: TextStyle): TextStyle =
    if (label == ForecastModelLabel.STACKED) {
        buttonStyle.copy(fontSize = STACKED_MODEL_FONT_SIZE, lineHeight = STACKED_MODEL_LINE_HEIGHT)
    } else {
        buttonStyle
    }

/** The width in dp of the model button around a name [textWidth] wide. */
internal fun modelButtonWidth(label: ForecastModelLabel, textWidth: Float): Float =
    MODEL_BUTTON_START_PADDING.value + MODEL_BUTTON_END_PADDING.value + MODEL_ICON_SIZE.value + textWidth +
        if (label == ForecastModelLabel.FULL) MODEL_ICON_SIZE.value + MODEL_ICON_GAP.value else 0f

@Composable
internal fun modelButtonTextStyle(): TextStyle = MaterialTheme.typography.labelMedium

/** The source line, smaller than any other text of the header. */
@Composable
internal fun captionTextStyle(scales: Boolean = true): TextStyle {
    val fontScale = LocalDensity.current.fontScale
    val size = if (scales) CAPTION_FONT_SIZE else (CAPTION_FONT_SIZE.value / fontScale).sp
    return MaterialTheme.typography.labelSmall.copy(fontSize = size, lineHeight = size * CAPTION_LINE_HEIGHT_FACTOR)
}

/** The source without "by" in any language: the address itself. */
internal const val OPEN_METEO_SITE = "open-meteo.com"

/** Names the data source, with or without "by", and the age of an outdated forecast in red. */
@Composable
private fun ForecastCaption(
    strings: ForecastScreenStrings,
    showsBy: Boolean,
    age: ForecastAge?,
    isOutdated: Boolean,
    scales: Boolean,
) {
    val outdatedStyle = SpanStyle(color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
    val source = if (showsBy) strings.dataAttribution else OPEN_METEO_SITE
    val shownAge = age?.takeIf { isOutdated }?.let(strings::age)
    val text = buildAnnotatedString {
        append(source)
        val site = source.indexOf(OPEN_METEO_SITE)
        if (site >= 0) {
            addStyle(SpanStyle(textDecoration = TextDecoration.Underline), site, site + OPEN_METEO_SITE.length)
        }
        if (shownAge != null) {
            append("\n")
            withStyle(outdatedStyle) { append(shownAge) }
        }
    }
    // Screen readers always hear the whole source, whatever the width left for it.
    val spoken = strings.dataAttribution + shownAge?.let { " · $it" }.orEmpty()
    val screenReaderName = strings.captionName(spoken, isOutdated) ?: spoken.takeIf { it != text.text }
    var siteBounds by remember { mutableStateOf<Rect?>(null) }
    // Its own node: the model button around it must not take the link and the age into its name.
    Box(modifier = Modifier.semantics(mergeDescendants = true) {}) {
        Text(
            text = text,
            style = captionTextStyle(scales),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            onTextLayout = { layout ->
                siteBounds = text.indexOf(OPEN_METEO_SITE).takeIf { it >= 0 }
                    ?.let { layout.getPathForRange(it, it + OPEN_METEO_SITE.length).getBounds() }
            },
            modifier = Modifier
                .testTag(ForecastTestTags.FORECAST_CAPTION)
                .semantics { screenReaderName?.let { contentDescription = it } },
        )
        siteBounds?.let { SiteLink(it) }
    }
}

/**
 * Open-Meteo asks for a link beside its data. It lies over its words in the caption, because a link inside
 * the text would have no name on the web.
 */
@Composable
private fun SiteLink(bounds: Rect) {
    val uriHandler = LocalUriHandler.current
    val size = with(LocalDensity.current) { bounds.size.toDpSize() }
    // Screen readers on Android recognize a link by this annotation; there is no role for it.
    val spokenLink = buildAnnotatedString {
        withLink(LinkAnnotation.Url(OPEN_METEO_URL)) { append(OPEN_METEO_SITE) }
    }
    // The words lie in the model button: a touch target grown to the usual size would take taps meant for it.
    val viewConfiguration = LocalViewConfiguration.current
    val exactTarget = remember(viewConfiguration) {
        object : ViewConfiguration by viewConfiguration {
            override val minimumTouchTargetSize: DpSize get() = DpSize.Zero
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides exactTarget) {
        Box(
            modifier = Modifier
                .offset { bounds.topLeft.round() }
                .size(size)
                .testTag(ForecastTestTags.FORECAST_CAPTION_LINK)
                .pointerHoverIcon(PointerIcon.Hand)
                .clickable { uriHandler.openUri(OPEN_METEO_URL) }
                .semantics { this.text = spokenLink },
        )
    }
}

private const val OPEN_METEO_URL = "https://$OPEN_METEO_SITE/"

private val MODEL_BLOCK_MIN_HEIGHT = 48.dp
private val MODEL_BUTTON_HEIGHT = 30.dp
private val MODEL_BUTTON_START_PADDING = 12.dp
private val MODEL_BUTTON_END_PADDING = 6.dp
private val MODEL_ICON_SIZE = 18.dp
private val MODEL_ICON_GAP = 6.dp
private val MIN_MODEL_FONT_SIZE = 9.sp
private const val MODEL_FONT_SIZE_STEP = 0.5f
private val STACKED_MODEL_FONT_SIZE = 11.sp
private val STACKED_MODEL_LINE_HEIGHT = 1.2.em
private val CAPTION_FONT_SIZE = 10.sp
private const val CAPTION_LINE_HEIGHT_FACTOR = 1.3f

@Composable
internal fun ForecastModelList(
    strings: ForecastScreenStrings,
    selectedModel: ForecastModel,
    resolvedModel: ForecastModel?,
    onModelSelected: (ForecastModel) -> Unit,
    onOpenHelp: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
    ) {
        // Where the header has no room for the help button, it is the first row here.
        if (onOpenHelp != null) {
            HelpRow(text = strings.openHelp, onClick = onOpenHelp)
            Spacer(modifier = Modifier.height(16.dp))
        }
        Text(
            text = strings.weatherModel,
            style = MaterialTheme.typography.titleMedium,
        )
        if (resolvedModel != null && resolvedModel != selectedModel) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = strings.fellBackTo(resolvedModel.displayName),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(modifier = Modifier.height(16.dp))

        forecastModelDisplayOrder.forEach { model ->
            val isSelected = model == selectedModel
            ModelOptionRow(
                strings = strings,
                model = model,
                isSelected = isSelected,
                onClick = { onModelSelected(model) },
            )
        }
    }
}

@Composable
private fun HelpRow(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().testTag(ForecastTestTags.MODEL_LIST_HELP),
        color = MaterialTheme.colorScheme.surface,
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(imageVector = Icons.Outlined.Info, contentDescription = null)
            Spacer(modifier = Modifier.width(16.dp))
            Text(text = text, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

private val forecastModelDisplayOrder: List<ForecastModel> =
    ForecastModel.entries.filterNot { it == ForecastModel.BEST_MATCH } + ForecastModel.BEST_MATCH

@Composable
private fun ModelOptionRow(
    strings: ForecastScreenStrings,
    model: ForecastModel,
    isSelected: Boolean,
    onClick: () -> Unit,
) {
    val screenReaderName = strings.modelOptionName(model.displayName, isSelected)
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ForecastTestTags.MODEL_OPTION_PREFIX + model.apiName)
            .semantics { screenReaderName?.let { contentDescription = it } },
        color = if (isSelected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        shape = MaterialTheme.shapes.medium,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = model.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = model.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (isSelected) {
                Icon(
                    imageVector = Icons.Outlined.Check,
                    contentDescription = strings.selected,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ForecastModelBlockPreview() {
    CloudbasePredictorTheme {
        ForecastModelBlock(
            strings = PreviewForecastScreenStrings,
            selectedModel = ForecastPreviewData.readyState.selectedModel,
            resolvedModel = ForecastPreviewData.readyState.resolvedModel,
            label = ForecastModelLabel.FULL,
            showsBy = true,
            age = ForecastPreviewData.readyState.age,
            isOutdated = false,
            onClick = {},
            width = 120.dp,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForecastModelBlockOutdatedPreview() {
    CloudbasePredictorTheme {
        ForecastModelBlock(
            strings = PreviewForecastScreenStrings,
            selectedModel = ForecastPreviewData.outdatedState.selectedModel,
            resolvedModel = ForecastPreviewData.outdatedState.resolvedModel,
            label = ForecastModelLabel.SHORT,
            showsBy = false,
            age = ForecastPreviewData.outdatedState.age,
            isOutdated = true,
            onClick = {},
            width = 80.dp,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForecastModelBlockFallbackPreview() {
    CloudbasePredictorTheme {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ForecastModelLabel.entries.forEach { label ->
                ForecastModelBlock(
                    strings = PreviewForecastScreenStrings,
                    selectedModel = ForecastPreviewData.fallbackState.selectedModel,
                    resolvedModel = ForecastPreviewData.fallbackState.resolvedModel,
                    label = label,
                    showsBy = false,
                    age = ForecastPreviewData.fallbackState.age,
                    isOutdated = false,
                    onClick = {},
                    width = if (label == ForecastModelLabel.STACKED) 100.dp else 180.dp,
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ForecastModelListPreview() {
    CloudbasePredictorTheme {
        ForecastModelList(
            strings = PreviewForecastScreenStrings,
            selectedModel = ForecastModel.ICON_D2,
            resolvedModel = ForecastModel.ICON_EU,
            onModelSelected = {},
            onOpenHelp = {},
        )
    }
}
