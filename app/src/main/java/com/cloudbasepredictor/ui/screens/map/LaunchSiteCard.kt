@file:Suppress("FunctionNaming", "TooManyFunctions")

package com.cloudbasepredictor.ui.screens.map

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.R
import com.cloudbasepredictor.data.units.AltitudeUnit
import com.cloudbasepredictor.model.LaunchSiteActivity
import com.cloudbasepredictor.model.LaunchSiteTopic
import com.cloudbasepredictor.model.LaunchTextCatalog
import com.cloudbasepredictor.model.LaunchTextLanguages
import com.cloudbasepredictor.model.ParaglidingLaunchSite
import com.cloudbasepredictor.model.SavedPlace
import com.cloudbasepredictor.ui.components.MapTestTags
import com.cloudbasepredictor.ui.places.FACT_SEPARATOR
import com.cloudbasepredictor.ui.places.LaunchSiteCardContent
import com.cloudbasepredictor.ui.places.LaunchSiteCardSection
import com.cloudbasepredictor.ui.places.LaunchSiteCardText
import com.cloudbasepredictor.ui.places.LaunchSiteCardTexts
import com.cloudbasepredictor.ui.places.LaunchSiteCreditLine
import com.cloudbasepredictor.ui.places.LaunchSiteCreditLink
import com.cloudbasepredictor.ui.places.LaunchSiteStatusChip
import com.cloudbasepredictor.ui.places.WindRoseImage
import com.cloudbasepredictor.ui.places.launchSiteCardContent
import com.cloudbasepredictor.ui.preview.LaunchSitePreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/**
 * The card of a launch site: its facts with the wind rose, the start of its texts and the credits of its sources.
 * "More" opens the same card with all texts by topic; beside it stands the button for their translations. The texts
 * scroll; the buttons stay visible, and so do the name and the credits where the card is high enough.
 */
@Composable
internal fun LaunchSiteCard(
    launchSite: ParaglidingLaunchSite,
    favoritePlace: SavedPlace? = null,
    onOpenForecast: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    altitudeUnit: AltitudeUnit = AltitudeUnit.METERS,
    startsOpen: Boolean = false,
    /** The languages whose translation is shown. */
    translatedTexts: Set<LaunchTextLanguages> = emptySet(),
    onTextsTranslated: (Set<LaunchTextLanguages>, Boolean) -> Unit = { _, _ -> },
    translationCatalog: LaunchTextCatalog? = null,
) {
    val rowTexts = rememberPlacesSheetStrings().rows
    val cardTexts = rememberLaunchSiteCardTexts()
    val content = remember(
        launchSite, favoritePlace?.name, altitudeUnit, rowTexts, cardTexts, translatedTexts, translationCatalog,
    ) {
        launchSiteCardContent(
            launchSite, favoritePlace?.name, altitudeUnit, rowTexts, cardTexts, translatedTexts,
            translationCatalog ?: LaunchTextCatalog(cardTexts.languageTag),
        )
    }
    var isOpen by rememberSaveable(launchSite.id) { mutableStateOf(startsOpen) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f)),
    ) {
        key(launchSite.id) {
            SelectionCardContent(
                spacing = LAUNCH_SITE_CARD_SPACING,
                onDismiss = onDismiss,
                onOpenForecast = onOpenForecast,
                header = { CardHeader(content) },
                footer = { CardCredits(content.credits) },
            ) {
                CardDetails(content, isOpen)
                if (content.canOpen) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CardTextButton(
                            onClick = { isOpen = !isOpen },
                            modifier = Modifier.testTag(MapTestTags.SELECTION_CARD_MORE_BUTTON),
                        ) {
                            Text(if (isOpen) cardTexts.less else cardTexts.more)
                            Text(if (isOpen) " ▴" else " ▾", modifier = Modifier.clearAndSetSemantics {})
                        }
                        content.translation?.takeIf { isOpen || it.isOnClosedCard }?.let { translation ->
                            CardTextButton(
                                onClick = { onTextsTranslated(translation.languages, translation.showsTranslation) },
                                modifier = Modifier.testTag(MapTestTags.SELECTION_CARD_TRANSLATION_BUTTON),
                            ) {
                                Text(translation.label)
                            }
                        }
                    }
                }
                if (isOpen) content.sections.forEach { CardSection(it) }
            }
        }
    }
}

/** Without the least width of a button, which would move a short label off the edge of the texts. */
@Composable
private fun CardTextButton(onClick: () -> Unit, modifier: Modifier, label: @Composable RowScope.() -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minWidth = 1.dp),
        contentPadding = PaddingValues(end = 12.dp),
        content = label,
    )
}

@Composable
private fun CardHeader(content: LaunchSiteCardContent) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        // It stands outside the scroll: a name without end would take the room of the texts and the buttons.
        Text(
            text = content.title,
            style = MaterialTheme.typography.titleMedium,
            maxLines = TITLE_MAX_LINES,
            overflow = TextOverflow.Ellipsis,
        )
        content.status?.let { LaunchSiteStatusChip(it) }
    }
}

/** Everything over the "More" button; an open card tells the warning and the description below it, in full. */
@Composable
private fun CardDetails(content: LaunchSiteCardContent, isOpen: Boolean) {
    val names = listOfNotNull(content.originalName) + if (isOpen) content.otherNames else emptyList()
    names.forEach { SmallText(it) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content.rose?.let { WindRoseImage(it) }
        Column(modifier = Modifier.weight(1f)) {
            content.facts.forEach {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SmallText(content.coordinates)
        }
    }
    if (!isOpen) {
        content.warning?.let { warning ->
            WarningBox {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val title = content.sections.first { it.isWarning }.title
                    Text(
                        text = WARNING_SIGN,
                        modifier = Modifier.clearAndSetSemantics { contentDescription = title },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Column {
                        warning.translationMark?.let { OriginText(it) }
                        Text(
                            text = warning.text,
                            style = MaterialTheme.typography.bodySmall.inLanguageOf(warning),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        content.summary?.let { summary ->
            Column {
                summary.translationMark?.let { OriginText(it) }
                Text(
                    text = summary.text,
                    style = MaterialTheme.typography.bodySmall.inLanguageOf(summary),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun CardSection(section: LaunchSiteCardSection) {
    val texts = @Composable {
        Row(
            modifier = Modifier.semantics(mergeDescendants = true) { heading() },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (section.isWarning) Text(WARNING_SIGN, modifier = Modifier.clearAndSetSemantics {})
            Text(text = section.title, style = MaterialTheme.typography.titleSmall)
        }
        section.texts.forEach { text ->
            OriginText(text.origin)
            Text(text = text.text, style = MaterialTheme.typography.bodySmall.inLanguageOf(text))
            text.outdatedTranslation?.let { earlier ->
                val color = MaterialTheme.colorScheme.onSurfaceVariant
                Column(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp)) {
                    OriginText(earlier.label, color = color)
                    Text(
                        text = earlier.text,
                        style = MaterialTheme.typography.bodySmall.copy(localeList = LocaleList(earlier.language)),
                        color = color,
                    )
                }
            }
        }
    }
    if (section.isWarning) {
        WarningBox { Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { texts() } }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) { texts() }
    }
}

/** Where a text comes from, or how it was translated. */
@Composable
private fun OriginText(text: String, color: Color = MaterialTheme.colorScheme.primary) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = color,
    )
}

@Composable
private fun WarningBox(content: @Composable () -> Unit) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < DARK_LUMINANCE
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        color = if (isDark) WarningDark else WarningLight,
        contentColor = if (isDark) OnWarningDark else OnWarningLight,
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) { content() }
    }
}

/** A line for each source, whose name leads to the page of the launch there. */
@Composable
private fun CardCredits(credits: List<LaunchSiteCreditLine>) {
    val linkStyles = TextLinkStyles(
        SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline),
    )
    Column {
        credits.forEach { credit ->
            Text(
                text = remember(credit, linkStyles) { credit.withLinks(linkStyles) },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun LaunchSiteCreditLine.withLinks(styles: TextLinkStyles) = buildAnnotatedString {
    fun append(link: LaunchSiteCreditLink) {
        val url = link.url
        if (url == null) append(link.label) else withLink(LinkAnnotation.Url(url, styles)) { append(link.label) }
    }
    append(before)
    links.forEachIndexed { index, link ->
        if (index > 0) append(", ")
        append(link)
    }
    append(after)
    change?.let {
        append(FACT_SEPARATOR)
        append(it)
    }
}

@Composable
private fun SmallText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Tells a screen reader which language to speak. */
private fun TextStyle.inLanguageOf(text: LaunchSiteCardText): TextStyle =
    text.language?.let { copy(localeList = LocaleList(it)) } ?: this

@Composable
internal fun rememberLaunchSiteCardTexts(): LaunchSiteCardTexts {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) { launchSiteCardTexts(context) }
}

internal fun launchSiteCardTexts(context: Context): LaunchSiteCardTexts {
    // The shared code puts the value where `%s` stands.
    fun named(id: Int) = context.getString(id, "%s")
    return LaunchSiteCardTexts(
        languageTag = context.resources.configuration.locales[0].toLanguageTag(),
        french = context.getString(R.string.map_launch_site_text_french),
        english = context.getString(R.string.map_launch_site_text_english),
        originalName = named(R.string.map_launch_site_original_name_format),
        wind = named(R.string.map_launch_site_wind_format),
        possibleDirections = named(R.string.map_launch_site_possible_directions),
        rose = context.getString(R.string.map_launch_site_rose),
        roseGood = named(R.string.map_launch_site_rose_good),
        rosePossible = named(R.string.map_launch_site_rose_possible),
        roseBad = named(R.string.map_launch_site_rose_bad),
        roseUnknown = named(R.string.map_launch_site_rose_unknown),
        activities = LaunchSiteActivity.entries.associateWith { context.getString(it.labelRes()) },
        topics = LaunchSiteTopic.entries.associateWith { context.getString(it.labelRes()) },
        more = context.getString(R.string.map_launch_site_more),
        less = context.getString(R.string.map_launch_site_less),
        showTranslation = context.getString(R.string.map_launch_site_show_translation),
        showOriginal = context.getString(R.string.map_launch_site_show_original),
        machineTranslation = context.getString(R.string.map_launch_site_machine_translation),
        outdatedTranslation = context.getString(R.string.map_launch_site_outdated_translation),
        suggestChange = context.getString(R.string.map_launch_site_suggest_change),
    )
}

private fun LaunchSiteActivity.labelRes(): Int = when (this) {
    LaunchSiteActivity.PARAGLIDING -> R.string.map_launch_site_activity_paragliding
    LaunchSiteActivity.HANG_GLIDING -> R.string.map_launch_site_activity_hang_gliding
    LaunchSiteActivity.WINCH -> R.string.map_launch_site_activity_winch
    LaunchSiteActivity.THERMALS -> R.string.map_launch_site_activity_thermals
    LaunchSiteActivity.SOARING -> R.string.map_launch_site_activity_soaring
    LaunchSiteActivity.CROSS_COUNTRY -> R.string.map_launch_site_activity_cross_country
    LaunchSiteActivity.FLATLAND -> R.string.map_launch_site_activity_flatland
    LaunchSiteActivity.HIKE -> R.string.map_launch_site_activity_hike
}

private fun LaunchSiteTopic.labelRes(): Int = when (this) {
    LaunchSiteTopic.WARNINGS -> R.string.map_launch_site_topic_warnings
    LaunchSiteTopic.DESCRIPTION -> R.string.map_launch_site_topic_description
    LaunchSiteTopic.ACCESS -> R.string.map_launch_site_topic_access
    LaunchSiteTopic.RULES -> R.string.map_launch_site_topic_rules
    LaunchSiteTopic.WEATHER -> R.string.map_launch_site_topic_weather
    LaunchSiteTopic.COMMENTS -> R.string.map_launch_site_topic_comments
}

private const val WARNING_SIGN = "⚠"
private const val TITLE_MAX_LINES = 3
private const val DARK_LUMINANCE = 0.5f
private val WarningLight = Color(0xFFFDF0D5)
private val OnWarningLight = Color(0xFF3A2A08)
private val WarningDark = Color(0xFF40351D)
private val OnWarningDark = Color(0xFFFFE5B4)

@Preview(showBackground = true)
@Composable
private fun LaunchSiteCardPreview() {
    CloudbasePredictorTheme {
        LaunchSiteCard(launchSite = LaunchSitePreviewData.twoSources, onOpenForecast = {}, onDismiss = {})
    }
}

@Preview(showBackground = true)
@Composable
private fun SparseLaunchSiteCardPreview() {
    CloudbasePredictorTheme {
        LaunchSiteCard(launchSite = LaunchSitePreviewData.sparse, onOpenForecast = {}, onDismiss = {})
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun TranslatedLaunchSiteCardPreview() {
    CloudbasePredictorTheme {
        LaunchSiteCard(
            launchSite = LaunchSitePreviewData.translatedCard,
            onOpenForecast = {},
            onDismiss = {},
            translatedTexts = LaunchSitePreviewData.frenchToEnglish,
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun OutdatedLaunchSiteCardPreview() {
    CloudbasePredictorTheme {
        LaunchSiteCard(
            launchSite = LaunchSitePreviewData.lenggries,
            onOpenForecast = {},
            onDismiss = {},
            startsOpen = true,
            translatedTexts = LaunchSitePreviewData.frenchToEnglish,
        )
    }
}

@Preview(showBackground = true, heightDp = 560)
@Composable
private fun OpenLaunchSiteCardPreview() {
    CloudbasePredictorTheme(darkTheme = true) {
        LaunchSiteCard(
            launchSite = LaunchSitePreviewData.restricted,
            onOpenForecast = {},
            onDismiss = {},
            modifier = Modifier.heightIn(max = 560.dp),
            startsOpen = true,
        )
    }
}

/** As in the lowest map under the forecast: the buttons stand beside the name. */
@Preview(showBackground = true)
@Composable
private fun ShortLaunchSiteCardPreview() {
    CloudbasePredictorTheme {
        LaunchSiteCard(
            launchSite = LaunchSitePreviewData.twoSources,
            onOpenForecast = null,
            onDismiss = {},
            modifier = Modifier.height(80.dp),
        )
    }
}
