@file:Suppress("FunctionNaming", "LongParameterList", "TooManyFunctions")

package com.cloudbasepredictor.ui.screens.forecast

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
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
    val fullName = modelLabel(selectedModel, resolvedModel, ForecastModelLabel.FULL)
    val shownName = modelLabel(selectedModel, resolvedModel, label)
    // The short code is spoken in full, and not read again after that name; the platform may name the button.
    val screenReaderName = strings.modelButtonName(fullName) ?: fullName.takeIf { it != shownName }
    val shownNameSemantics = if (screenReaderName != null) Modifier.clearAndSetSemantics {} else Modifier

    Column(
        modifier = modifier
            .width(width)
            .heightIn(min = MODEL_BLOCK_MIN_HEIGHT)
            .testTag(ForecastTestTags.MODEL_SELECTOR_BUTTON)
            .keepsFocus(FocusKey.MODEL)
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { screenReaderName?.let { contentDescription = it } },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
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
            Text(
                text = shownName,
                style = style,
                color = contentColor,
                maxLines = 1,
                // On the narrowest screens with the largest fonts the code shrinks rather than being cut.
                autoSize = TextAutoSize.StepBased(minFontSize = MIN_MODEL_FONT_SIZE, maxFontSize = style.fontSize),
                modifier = Modifier.weight(1f, fill = false).then(shownNameSemantics),
            )
            Icon(
                imageVector = Icons.Outlined.ArrowDropDown,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(MODEL_ICON_SIZE),
            )
        }
        ForecastCaption(
            strings = strings,
            showsBy = showsBy,
            age = age,
            isOutdated = isOutdated,
            scales = captionScales,
        )
    }
}

/** The text of the model button: the selected model, and the one Best Effort chose, as [label] allows. */
internal fun modelLabel(
    selectedModel: ForecastModel,
    resolvedModel: ForecastModel?,
    label: ForecastModelLabel,
): String = when {
    label == ForecastModelLabel.SHORT -> selectedModel.shortName
    selectedModel == ForecastModel.BEST_MATCH && resolvedModel != null && resolvedModel != ForecastModel.BEST_MATCH ->
        "${selectedModel.displayName} (${resolvedModel.displayName})"
    else -> selectedModel.displayName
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
