@file:Suppress("FunctionNaming", "LongParameterList")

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import com.cloudbasepredictor.data.forecast.ForecastAge
import com.cloudbasepredictor.model.ForecastModel
import com.cloudbasepredictor.ui.preview.ForecastPreviewData
import com.cloudbasepredictor.ui.preview.PreviewForecastScreenStrings
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** Lies over the chart: the selected model, and below it the data source with the age of the forecast. */
@Composable
internal fun ForecastModelButton(
    strings: ForecastScreenStrings,
    selectedModel: ForecastModel,
    resolvedModel: ForecastModel?,
    onClick: () -> Unit,
    age: ForecastAge?,
    isOutdated: Boolean,
    modifier: Modifier = Modifier,
) {
    val label = when {
        selectedModel == ForecastModel.BEST_MATCH &&
            resolvedModel != null &&
            resolvedModel != ForecastModel.BEST_MATCH ->
            "${selectedModel.displayName} (${resolvedModel.displayName})"
        else -> selectedModel.displayName
    }
    val screenReaderName = strings.modelButtonName(label)

    ButtonWithCaption(modifier = modifier) {
        FilledTonalButton(
            onClick = onClick,
            modifier = Modifier
                .testTag(ForecastTestTags.MODEL_SELECTOR_BUTTON)
                .semantics { screenReaderName?.let { contentDescription = it } },
        ) {
            Icon(
                imageVector = Icons.Outlined.Tune,
                contentDescription = null,
                modifier = Modifier.height(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium)
        }
        ForecastCaption(strings = strings, age = age, isOutdated = isOutdated)
    }
}

/** Keeps the button at the end whatever the width of the caption below it, which is centered while it fits. */
@Composable
private fun ButtonWithCaption(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val (button, caption) = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val width = maxOf(button.width, caption.width)
        layout(width, button.height + caption.height) {
            button.placeRelative(width - button.width, 0)
            caption.placeRelative(width - maxOf(caption.width, (button.width + caption.width) / 2), button.height)
        }
    }
}

/** Names the data source and the age of the forecast; an outdated age is red and is spoken as such. */
@Composable
private fun ForecastCaption(strings: ForecastScreenStrings, age: ForecastAge?, isOutdated: Boolean) {
    val outdatedStyle = SpanStyle(color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
    val text = buildAnnotatedString {
        append(strings.dataAttribution)
        val site = strings.dataAttribution.indexOf(OPEN_METEO_SITE)
        if (site >= 0) {
            addStyle(SpanStyle(textDecoration = TextDecoration.Underline), site, site + OPEN_METEO_SITE.length)
        }
        if (age != null) {
            append(" · ")
            withStyle(if (isOutdated) outdatedStyle else SpanStyle()) { append(strings.age(age)) }
        }
    }
    val screenReaderName = strings.captionName(text.text, isOutdated)
    var siteBounds by remember { mutableStateOf<Rect?>(null) }
    // The charts below are colored, so the text brings its own background.
    Box(
        modifier = Modifier
            .background(
                color = MaterialTheme.colorScheme.background.copy(alpha = CAPTION_BACKGROUND_ALPHA),
                shape = MaterialTheme.shapes.extraSmall,
            )
            .padding(horizontal = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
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

private const val OPEN_METEO_SITE = "open-meteo.com"
private const val OPEN_METEO_URL = "https://$OPEN_METEO_SITE/"
private const val CAPTION_BACKGROUND_ALPHA = 0.85f

@Composable
internal fun ForecastModelList(
    strings: ForecastScreenStrings,
    selectedModel: ForecastModel,
    resolvedModel: ForecastModel?,
    onModelSelected: (ForecastModel) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp),
    ) {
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
private fun ForecastModelButtonPreview() {
    CloudbasePredictorTheme {
        ForecastModelButton(
            strings = PreviewForecastScreenStrings,
            selectedModel = ForecastModel.ICON_D2,
            resolvedModel = ForecastModel.ICON_D2,
            onClick = {},
            age = ForecastPreviewData.readyState.age,
            isOutdated = false,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ForecastModelButtonOutdatedPreview() {
    CloudbasePredictorTheme {
        ForecastModelButton(
            strings = PreviewForecastScreenStrings,
            selectedModel = ForecastModel.ICON_D2,
            resolvedModel = ForecastModel.ICON_D2,
            onClick = {},
            age = ForecastPreviewData.outdatedState.age,
            isOutdated = true,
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
        )
    }
}
