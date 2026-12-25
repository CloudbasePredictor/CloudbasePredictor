package com.cloudbasepredictor.ui.screens.forecast.views

import com.cloudbasepredictor.ui.screens.forecast.ThermicForecastChartUiModel
import com.cloudbasepredictor.ui.screens.forecast.ThermicSlotDiagnostics
import com.cloudbasepredictor.ui.screens.forecast.aggregatedForDisplay
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThermicCloudLayerTest {
    // 1 km of height is 100 px, from 0 km at y = 500 to 5 km at y = 0; each hour is 40 px wide.
    private val geometry = ThermicChartGeometry(
        plotLeft = 0f,
        plotTop = 0f,
        plotRight = 400f,
        plotBottom = 500f,
        columnWidth = 40f,
        minAltitudeKm = 0f,
        maxAltitudeKm = 5f,
    )
    private val metrics = ThermicCloudMetrics(
        minCumulusHeightPx = 8f,
        possibleHeightPx = 22f,
        bumpDepthPx = 10f,
        bumpWidthPx = 22f,
        edgeOverhangPx = 6f,
    )

    @Test
    fun neighbouringHoursOfOneKindShareAnOutline() {
        val shapes = shapes(cloud(1.5f, 2.5f), cloud(1.6f, 2.8f), null, mark(1.2f), mark(1.3f), cloud(1.4f, 2.0f))

        assertEquals(
            listOf(ThermicCloudKind.CUMULUS, ThermicCloudKind.POSSIBLE, ThermicCloudKind.CUMULUS),
            shapes.map { it.kind },
        )
        assertEquals(listOf(2, 2, 1), shapes.map { it.columns.size })
        assertEquals(listOf(0f, 120f, 200f), shapes.map { it.columns.first().left })
    }

    @Test
    fun cumulusReachesFromTheBaseToTheMoistTop() {
        val column = shapes(cloud(1.5f, 2.5f)).single().columns.single()

        assertEquals(350f, column.baseY, 0.01f)
        assertEquals(250f, column.topY, 0.01f)
        assertEquals(40f, column.right - column.left, 0.01f)
    }

    @Test
    fun aVeryThinCloudKeepsAVisibleHeight() {
        val thin = shapes(cloud(2.2f, 2.22f)).single().columns.single()
        val withoutTop = shapes(cloud(2.2f, null)).single().columns.single()

        assertEquals(metrics.minCumulusHeightPx, thin.baseY - thin.topY, 0.01f)
        assertEquals(metrics.minCumulusHeightPx, withoutTop.baseY - withoutTop.topY, 0.01f)
    }

    @Test
    fun theMarkHasAFixedHeightBecauseItsTopIsUnknown() {
        val low = shapes(mark(0.8f)).single().columns.single()
        val high = shapes(mark(2.4f)).single().columns.single()

        assertEquals(420f, low.baseY, 0.01f)
        assertEquals(metrics.possibleHeightPx, low.baseY - low.topY, 0.01f)
        assertEquals(metrics.possibleHeightPx, high.baseY - high.topY, 0.01f)
    }

    @Test
    fun aBaseJumpingAboveTheCloudBeforeStartsANewOutline() {
        val shapes = shapes(cloud(1.0f, 1.4f), cloud(1.3f, 2.0f), cloud(2.5f, 3.5f))

        assertEquals(listOf(2, 1), shapes.map { it.columns.size })
    }

    @Test
    fun aCloudAboveTheChartTopIsLeftToTheClipping() {
        val column = shapes(cloud(2.0f, 7.0f)).single().columns.single()

        assertTrue(column.topY < geometry.plotTop)
        assertEquals(300f, column.baseY, 0.01f)
    }

    @Test
    fun aTallerHourRisesFromItsNeighboursWithShouldersNotAsAFinger() {
        // The middle hour reaches 0.4 km (40 px) above both neighbours.
        val shape = shapes(cloud(1.5f, 2.4f), cloud(1.5f, 2.8f), cloud(1.5f, 2.4f)).single()
        val top = thermicCloudTopOutline(shape, metrics)
        val step = 40f

        // Between the middles of the outer hours (the outer sides of a cloud are steep by design) samples lie 2 px
        // apart, so a wall at the edge of the hour would rise most of the step between two of them. The bumps alone,
        // on a flat cloud, rise about 3 px over 2 px.
        val between = top.filter { it.x in 20f..100f }
        val steepestRise = between.zipWithNext().maxOf { (a, b) -> abs(b.y - a.y) }
        assertTrue(steepestRise < step / 5f, "steepest rise between samples: $steepestRise px")
        // At the edge between the hours the top lies near half way, a shoulder.
        val atEdge = top.minBy { abs(it.x - 40f) }.y
        assertTrue(atEdge in 235f..255f, "top at the edge of the taller hour: $atEdge")
        assertEquals(220f, top.minOf { it.y }, 1f)
        assertEquals(260f, top.minBy { abs(it.x - 20f) }.y, 1f)
    }

    @Test
    fun aSingleDeepHourIsATowerWithARoundTop() {
        val shape = shapes(cloud(1.5f, 2.7f)).single()
        val top = thermicCloudTopOutline(shape, metrics)
        val baseWidth = top.last().x - top.first().x

        // The rounded ends reach a little beyond the hour.
        assertTrue(top.first().x < 0f && top.last().x > 40f)
        assertEquals(350f, top.first().y, 1.5f)
        // Its sides lean inward: narrower high up than at the base, unlike a pill.
        val high = top.filter { it.y < 350f - 120f * 0.7f }
        assertTrue(high.maxOf { it.x } - high.minOf { it.x } < 0.85f * baseWidth)
        // Its top is round, unlike a spike: a good part of the width lies within 5 px of the top.
        val nearTop = top.filter { it.y < 230f + 5f }
        val widthNearTop = nearTop.maxOf { it.x } - nearTop.minOf { it.x }
        assertTrue(widthNearTop > 0.25f * baseWidth, "width near the top: $widthNearTop of $baseWidth")
    }

    @Test
    fun aCloudBaseInTheBucketHidesTheMarkOfItsOtherHours() {
        val chart = ThermicForecastChartUiModel(
            timeSlots = listOf(600, 660, 720, 780),
            cells = emptyList(),
            cloudMarkers = emptyList(),
            slotDiagnostics = listOf(
                diagnostics(600, base = 1.5f, top = 2.0f, mark = null),
                diagnostics(660, base = null, top = null, mark = 1.2f),
                diagnostics(720, base = null, top = null, mark = 1.2f),
                diagnostics(780, base = null, top = null, mark = 1.4f),
            ),
        )

        val aggregated = chart.aggregatedForDisplay(timeBucketSlotCount = 2, altitudeBucketStepKm = 0.05f)

        assertNull(aggregated.slotDiagnostics[0].cumulusPossibleKm)
        assertEquals(1.5f, aggregated.slotDiagnostics[0].cloudBaseKm)
        assertEquals(1.3f, aggregated.slotDiagnostics[1].cumulusPossibleKm!!, 0.001f)
    }

    private fun shapes(vararg columns: ThermicSlotDiagnostics?) =
        buildThermicCloudShapes(columns.toList(), geometry, metrics)

    private fun cloud(baseKm: Float, topKm: Float?) = diagnostics(0, base = baseKm, top = topKm, mark = null)

    private fun mark(heightKm: Float) = diagnostics(0, base = null, top = null, mark = heightKm)

    private fun diagnostics(minute: Int, base: Float?, top: Float?, mark: Float?) = ThermicSlotDiagnostics(
        startMinuteOfDayLocal = minute,
        topLowKm = 1.0f,
        topNominalKm = 1.2f,
        topHighKm = 1.4f,
        cloudBaseKm = base,
        moistEquilibriumTopKm = top,
        cumulusPossibleKm = mark,
        modelCapeJKg = null,
        computedCinJKg = 0f,
        lclKm = 1.3f,
        cclKm = base,
    )
}
