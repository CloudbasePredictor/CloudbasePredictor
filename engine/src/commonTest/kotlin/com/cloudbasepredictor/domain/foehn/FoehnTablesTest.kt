package com.cloudbasepredictor.domain.foehn

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.floor
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Every zone, limit and tenth of [FOEHN_ZONE_TABLES] against the frozen tables of the study
 * (`engine/src/commonTest/resources/foehn_tables_2026-12-26.json`), read the way the study reads them: a pressure
 * difference takes the share of the last row at or below it, below the first row the first row's share; a share
 * becomes tenths rounded half up.
 */
class FoehnTablesTest {
    private val frozen = Json.parseToJsonElement(frozenFoehnTablesJson).jsonObject
    private val zones = frozen.getValue("zones").jsonArray.map { it.jsonObject }

    @Test
    fun everyZoneOfTheAppHasATableOfTheStudy() {
        assertEquals(FoehnZone.entries.map { it.name }.toSet(), zones.map { it.text("zone") }.toSet())
        assertEquals(FoehnZone.entries.toSet(), FOEHN_ZONE_TABLES.keys)
        assertEquals(FOEHN_DRY_MAX_HUMIDITY_PERCENT, frozen.getValue("meta").jsonObject.number("dryMaxHumidityPercent"))
    }

    @Test
    fun everyLimitAndEveryTenthIsTheStudys() {
        zones.forEach { zone ->
            val name = zone.text("zone")
            val table = FoehnZone.valueOf(name).table
            val limits = zone.obj("limits")
            val possible = limits.number("possible")
            val expected = FoehnZoneTable(
                possibleHpa = possible,
                likelyHpa = limits.numberOrNull("likely"),
                dangerousHpa = limits.numberOrNull("dangerousFrom5"),
                dangerousFromThreeTenthsHpa = limits.numberOrNull("dangerousFrom3"),
                foehn = zone.obj("season").steps("foehn", possible),
                danger = zone.obj("season").steps("danger", possible),
                winterFoehn = zone.objOrNull("winter")?.steps("foehn", possible).orEmpty(),
                winterDanger = zone.objOrNull("winter")?.steps("danger", possible).orEmpty(),
                dry = zone.objOrNull("dry")?.let { dry ->
                    val dryLimits = dry.obj("limits")
                    val dryPossible = dryLimits.number("possible")
                    FoehnDryTable(
                        likelyHpa = dryLimits.numberOrNull("likely"),
                        dangerousHpa = dryLimits.numberOrNull("dangerousFrom5"),
                        dangerousFromThreeTenthsHpa = dryLimits.numberOrNull("dangerousFrom3"),
                        foehn = dry.steps("foehn", dryPossible),
                        danger = dry.steps("danger", dryPossible),
                        otherDaysFoehnTenths = tenths(dry.obj("otherDays").number("foehn")),
                        otherDaysDangerTenths = tenths(dry.obj("otherDays").number("danger")),
                    )
                },
                coldAir = zone.objOrNull("coldAir")?.let { cold ->
                    fun split(kind: String) = cold.obj(kind).let { side ->
                        FoehnSplitTable(
                            likelyHpa = side.obj("limits").numberOrNull("likely"),
                            dangerousHpa = side.obj("limits").numberOrNull("dangerousFrom5"),
                            foehn = side.steps("foehn", possible),
                            danger = side.steps("danger", possible),
                        )
                    }
                    FoehnColdAirTables(
                        withoutColdAir = split("withoutColdAir"),
                        withColdAir = split("withColdAir"),
                        winterWithoutColdAir = split("winterWithoutColdAir"),
                        winterWithColdAir = split("winterWithColdAir"),
                    )
                },
            )
            assertEquals(expected, table, name)
        }
    }

    @Test
    fun theSidesOfTheStudyAreTheSidesOfTheZones() {
        zones.forEach { zone ->
            val side = FoehnZone.valueOf(zone.text("zone")).side
            assertEquals(zone.text("side"), side.name, zone.text("zone"))
            // North of the ridge winter has its own table, south of it the dry-air step.
            assertEquals(side == RidgeSide.NORTH, zone.objOrNull("winter") != null)
            assertEquals(side == RidgeSide.SOUTH, zone.objOrNull("dry") != null)
            // The cold-air step was asked for north of the ridge up to 65 km.
            val coldAirZones = setOf(FoehnZone.NORTH_RIDGE.name, FoehnZone.NORTH_VALLEY.name)
            assertEquals(zone.text("zone") in coldAirZones, zone.objOrNull("coldAir") != null)
        }
    }

    /**
     * The steps of a table as the study reads it: at a pressure difference the share of the last row that starts at or
     * below it, and below the first row the first row's share; read at the lowest limit and at every row above it,
     * equal neighbours joined.
     */
    private fun JsonObject.steps(key: String, start: Double): List<FoehnStep> {
        val rows = getValue(key).jsonArray
            .map { row -> row.jsonArray.let { it[0].jsonPrimitive.double to it[1].jsonPrimitive.double } }
            .sortedBy { it.first }
        fun share(hpa: Double): Double = (rows.lastOrNull { it.first <= hpa } ?: rows.first()).second
        val points = (listOf(start) + rows.map { it.first }.filter { it > start }).distinct().sorted()
        val steps = mutableListOf<FoehnStep>()
        points.forEach { hpa ->
            val value = tenths(share(hpa))
            if (steps.lastOrNull()?.tenths != value) steps += FoehnStep(hpa, value)
        }
        return steps
    }

    private fun tenths(share: Double): Int = floor(share * TENTHS + HALF).toInt()

    private fun JsonObject.obj(key: String): JsonObject = getValue(key).jsonObject

    private fun JsonObject.objOrNull(key: String): JsonObject? = (get(key) as? JsonObject)

    private fun JsonObject.text(key: String): String = getValue(key).jsonPrimitive.content

    private fun JsonObject.number(key: String): Double = getValue(key).jsonPrimitive.double

    private fun JsonObject.numberOrNull(key: String): Double? =
        get(key)?.takeUnless { it is JsonNull }?.jsonPrimitive?.double

    private companion object {
        const val TENTHS = 10.0
        const val HALF = 0.5
    }
}
