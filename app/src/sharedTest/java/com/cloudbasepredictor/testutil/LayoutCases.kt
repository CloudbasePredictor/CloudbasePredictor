package com.cloudbasepredictor.testutil

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.FontScale
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.Locales
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.WindowInsets
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.then
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.math.roundToInt

/** A screen size, font scale and language that a layout must work at. */
internal data class LayoutCase(
    val size: DpSize,
    val fontScale: Float,
    val language: String = "en",
    /** The system bars and the cutout the window shows. */
    val systemBars: SystemBars = SystemBars.NONE,
) {
    override fun toString() =
        "${size.width.value.toInt()}x${size.height.value.toInt()}dp font=$fontScale $language" +
            if (systemBars == SystemBars.NONE) "" else " $systemBars"
}

/** The sizes, each with the bars a device of that size shows; the bars change from size to size. */
private val LayoutSizes = listOf(
    DpSize(320.dp, 568.dp) to listOf(SystemBars.GESTURE),
    DpSize(360.dp, 740.dp) to listOf(SystemBars.THREE_BUTTON),
    DpSize(412.dp, 915.dp) to listOf(SystemBars.TOP_CUTOUT),
    DpSize(600.dp, 960.dp) to listOf(SystemBars.GESTURE),
    // A tablet's taskbar is as high as three-button navigation.
    DpSize(840.dp, 1180.dp) to listOf(SystemBars.THREE_BUTTON),
)
private val FontScales = listOf(1f, 1.3f, 2f)

/**
 * Pages beside the navigation rail that are wider than the readable width: a phone on its side
 * (800 x 360 dp less the 80 dp rail), and the foldable both ways and the tablet both ways of
 * [LargeWindows] less the rail.
 */
private val PaneBesideRailSizes = listOf(
    // Turned one way the buttons stand at the right, turned the other way the cutout does.
    DpSize(720.dp, 360.dp) to listOf(SystemBars.SIDE_BUTTONS, SystemBars.SIDE_CUTOUT),
) + listOf(largeWindow(841, 701), largeWindow(701, 841), largeWindow(800, 1280), largeWindow(1280, 800))
    .map { it.forecastPane(besideMap = false) to listOf(SystemBars.THREE_BUTTON) }

internal fun layoutCases(vararg languages: String = arrayOf("en")): List<LayoutCase> =
    cases(LayoutSizes, languages)

/** [layoutCases] and the panes of a page that stands beside the navigation rail. */
internal fun layoutCasesWithRail(vararg languages: String = arrayOf("en")): List<LayoutCase> =
    cases(LayoutSizes + PaneBesideRailSizes, languages)

private fun cases(sizes: List<Pair<DpSize, List<SystemBars>>>, languages: Array<out String>): List<LayoutCase> =
    languages.flatMap { language ->
        sizes.flatMap { (size, bars) ->
            bars.flatMap { bar -> FontScales.map { LayoutCase(size, it, language, bar) } }
        }
    }

/**
 * The system bars and the display cutout of a window, in dp: a status bar at the top, a navigation
 * bar at the bottom or at the right ([navigationEnd]), and a cutout at the top or at the right.
 */
internal data class SystemBars(
    val name: String,
    val status: Float = 0f,
    val navigationBottom: Float = 0f,
    val navigationEnd: Float = 0f,
    val cutoutTop: Float = 0f,
    val cutoutEnd: Float = 0f,
) {
    override fun toString() = name

    /** What a layout that keeps clear of both the navigation bar and the cutout leaves free at the right. */
    val safeEnd: Float get() = maxOf(navigationEnd, cutoutEnd)

    /** In the lower of two panes, whose top edge is not that of the window. */
    fun belowOtherPane() = copy(name = "$name, status bar above the pane", status = 0f, cutoutTop = 0f)

    fun compat(density: Float): WindowInsetsCompat {
        fun px(dp: Float) = (dp * density).roundToInt()
        return WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, px(status), 0, 0))
            .setInsets(
                WindowInsetsCompat.Type.navigationBars(),
                Insets.of(0, 0, px(navigationEnd), px(navigationBottom)),
            )
            .setInsets(WindowInsetsCompat.Type.displayCutout(), Insets.of(0, px(cutoutTop), px(cutoutEnd), 0))
            .build()
    }

    companion object {
        val NONE = SystemBars("no bars")

        /** Gesture navigation: a thin bar at the bottom. */
        val GESTURE = SystemBars("gesture bars", status = 24f, navigationBottom = 24f)

        /** Three-button navigation at the bottom, or a tablet's taskbar. */
        val THREE_BUTTON = SystemBars("three-button bars", status = 24f, navigationBottom = 48f)

        /** A camera cutout in a status bar made as tall as it, with gesture navigation. */
        val TOP_CUTOUT = SystemBars("top cutout", status = 52f, navigationBottom = 24f, cutoutTop = 52f)

        /** A phone on its side with three-button navigation at the right edge. */
        val SIDE_BUTTONS = SystemBars("buttons at the right", status = 24f, navigationEnd = 48f)

        /** A phone on its side with the camera cutout at the right edge. */
        val SIDE_CUTOUT = SystemBars("cutout at the right", status = 24f, cutoutEnd = 32f)
    }
}

/**
 * Renders [content] for every combination of [cases] and [variants] in one composition and runs
 * [check] on each. All failures are reported together, so one run shows every broken size.
 *
 * The cases see only the [LayoutCase.systemBars] they name. Without that, an emulator that draws the
 * test activity edge to edge (API 35 and later) would hand them the bars of its own upright window, and
 * the forced size would scale them with its lower density: a 24 dp status bar turned into 42 dp at the
 * top of a 720 x 360 dp window, which no phone on its side has. The bars are given in pixels of the
 * density the forced size ends up with, so they keep their size in dp at any size.
 */
internal fun <T> ComposeContentTestRule.checkLayouts(
    cases: List<LayoutCase>,
    variants: List<T>,
    content: @Composable (T) -> Unit,
    check: LayoutCheck.(T) -> Unit,
) {
    var current by mutableStateOf(cases.first() to variants.first())
    setContent {
        val (case, variant) = current
        val screenDensity = LocalDensity.current.density
        key(case, variant) {
            // The density inside the forced size, known only after the first pass.
            var forcedDensity by remember { mutableFloatStateOf(screenDensity) }
            DeviceConfigurationOverride(
                DeviceConfigurationOverride.WindowInsets(case.systemBars.compat(forcedDensity)) then
                    DeviceConfigurationOverride.ForcedSize(case.size) then
                    DeviceConfigurationOverride.FontScale(case.fontScale) then
                    DeviceConfigurationOverride.Locales(LocaleList(case.language)),
            ) {
                val density = LocalDensity.current.density
                SideEffect { forcedDensity = density }
                CloudbasePredictorTheme {
                    Box(Modifier.fillMaxSize().testTag(LAYOUT_SCREEN_TAG)) { content(variant) }
                }
            }
        }
    }

    val problems = mutableListOf<String>()
    for (case in cases) {
        for (variant in variants) {
            runOnIdle { current = case to variant }
            waitForIdle()
            LayoutCheck(this, case).apply { check(variant) }
                .problems.mapTo(problems) { "$case, $variant: $it" }
        }
    }
    if (problems.isNotEmpty()) {
        throw AssertionError("${problems.size} layout problems:\n${problems.joinToString("\n")}")
    }
}

/** Measures the content of one [LayoutCase] in dp and collects what is wrong with it. */
internal class LayoutCheck(private val rule: ComposeContentTestRule, val case: LayoutCase) {
    val problems = mutableListOf<String>()

    private val screenNode = rule.onNodeWithTag(LAYOUT_SCREEN_TAG).fetchSemanticsNode()
    private val density = screenNode.layoutInfo.density.density
    val screen = Rect(Offset.Zero, screenNode.size.toSize() / density)

    // One walk of the tree instead of one query for each tag.
    private val byTag: Map<String, List<SemanticsNode>> by lazy {
        buildMap<String, MutableList<SemanticsNode>> {
            fun walk(node: SemanticsNode) {
                node.config.getOrNull(SemanticsProperties.TestTag)?.let { getOrPut(it) { mutableListOf() } += node }
                node.children.forEach(::walk)
            }
            // An insets override adds a root of its own.
            rule.onAllNodes(isRoot()).fetchSemanticsNodes().forEach(::walk)
        }
    }

    /** The nodes of the merged tree with [tag]. */
    fun tagged(tag: String): List<SemanticsNode> = byTag[tag].orEmpty()

    fun require(condition: Boolean, problem: () -> String) {
        if (!condition) problems += problem()
    }

    fun node(matcher: SemanticsMatcher, useUnmergedTree: Boolean = false): SemanticsNode =
        rule.onNode(matcher, useUnmergedTree).fetchSemanticsNode()

    fun nodes(matcher: SemanticsMatcher, useUnmergedTree: Boolean = false): List<SemanticsNode> =
        rule.onAllNodes(matcher, useUnmergedTree).fetchSemanticsNodes()

    /**
     * Every control lies inside the screen and has at least [minTarget] to itself. Compose extends
     * the touch area of a smaller control to 48 dp, so the extended areas must not overlap either.
     * In a [scrolling] screen the controls may be below or above the visible part. [area] is the part
     * of the screen that the controls belong to, such as a pane.
     */
    fun checkControls(
        controls: List<SemanticsNode>,
        scrolling: Boolean = false,
        minTarget: DpSize = TOUCH_TARGET,
        area: Rect = screen,
    ) {
        controls.forEach { control ->
            val bounds = control.boundsDp()
            val inside = bounds.left >= area.left - TOLERANCE_DP && bounds.right <= area.right + TOLERANCE_DP &&
                (scrolling || bounds.top >= area.top - TOLERANCE_DP && bounds.bottom <= area.bottom + TOLERANCE_DP)
            require(inside) { "${control.label()} is outside ${if (area == screen) "the screen" else area}: $bounds" }

            // A control squeezed out by its neighbours keeps a touch area but is not visible.
            val minSize = MIN_VISIBLE_SIZE_DP - FLOAT_SLACK_DP
            require(bounds.width >= minSize && bounds.height >= minSize) {
                "${control.label()} is only ${bounds.width} x ${bounds.height} dp"
            }

            val target = control.touchTargetDp(minTarget)
            val width = minOf(target.right, area.right) - maxOf(target.left, area.left)
            val height = if (scrolling) {
                target.height
            } else {
                minOf(target.bottom, area.bottom) - maxOf(target.top, area.top)
            }
            require(width >= minTarget.width.value - TOLERANCE_DP && height >= minTarget.height.value - TOLERANCE_DP) {
                "${control.label()} has a touch target of $width x $height dp"
            }
        }
        controls.forEachIndexed { index, first ->
            controls.drop(index + 1)
                .filterNot { second -> first.isAncestorOf(second) || second.isAncestorOf(first) }
                .forEach { second ->
                    val shared = first.touchTargetDp(minTarget).intersect(second.touchTargetDp(minTarget))
                    require(shared.width <= TOLERANCE_DP || shared.height <= TOLERANCE_DP) {
                        "${first.label()} and ${second.label()} share ${shared.width} x ${shared.height} dp"
                    }
                }
        }
    }

    fun SemanticsNode.boundsDp() = Rect(
        (positionInRoot - screenNode.positionInRoot) / density,
        size.toSize() / density,
    )

    private fun SemanticsNode.touchTargetDp(minTarget: DpSize): Rect {
        val bounds = boundsDp()
        val extraWidth = (minTarget.width.value - bounds.width).coerceAtLeast(0f) / 2
        val extraHeight = (minTarget.height.value - bounds.height).coerceAtLeast(0f) / 2
        return Rect(
            left = bounds.left - extraWidth,
            top = bounds.top - extraHeight,
            right = bounds.right + extraWidth,
            bottom = bounds.bottom + extraHeight,
        )
    }

    fun SemanticsNode.label(): String =
        config.getOrNull(SemanticsProperties.TestTag)
            ?: config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString()
            ?: config.getOrNull(SemanticsProperties.Text)?.joinToString()
            ?: "node $id"

    private fun SemanticsNode.isAncestorOf(other: SemanticsNode): Boolean =
        generateSequence(other.parent) { it.parent }.any { it.id == id }
}

internal fun SemanticsNode.textLayout(): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    checkNotNull(config[SemanticsActions.GetTextLayoutResult].action).invoke(results)
    return results.single()
}

/**
 * Whether all of the text stands in its one line. A line that is cut without an ellipsis reports only the
 * width of what is left, so its end has to be the end of the text. Rounding to whole pixels may leave the
 * line one pixel wider than its box.
 */
internal fun TextLayoutResult.isWholeLine(): Boolean =
    lineCount == 1 && !isLineEllipsized(0) && getLineEnd(0, visibleEnd = true) == layoutInput.text.length &&
        getLineRight(0) <= size.width + 1

internal val TOUCH_TARGET = DpSize(48.dp, 48.dp)

internal const val LAYOUT_SCREEN_TAG = "layout_screen"
private const val MIN_VISIBLE_SIZE_DP = 16f

// A line exactly 16 dp high may come out a few millionths short after the conversion from pixels.
private const val FLOAT_SLACK_DP = 0.01f

// Rounding to whole pixels moves an edge by up to one pixel on each side.
private const val TOLERANCE_DP = 1f
