package com.cloudbasepredictor.data.launch

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LaunchSiteNameIndexTest {
    @Test
    fun parsesRowsAndTheAttribution() = runTest {
        val index = LaunchSiteNameIndex.parse(
            "#launch-site-names\t1\n#source\tParaglidingEarth\n#license\tCC BY-SA 3.0\n" +
                "#columns\tid\tlatitude\tlongitude\tcountry\tname\n" +
                "5001\t47.6631\t11.5217\tde\tBrauneck Nordhang\n" +
                "geojson-3\t46.95\t8.01\t\tMeiringen Hasliberg\n",
        )

        assertEquals(LaunchSiteSnapshotAttribution("ParaglidingEarth", "CC BY-SA 3.0"), index.attribution)
        assertEquals(
            listOf(
                LaunchSiteName("5001", "Brauneck Nordhang", 47.6631, 11.5217, "de"),
                LaunchSiteName("geojson-3", "Meiringen Hasliberg", 46.95, 8.01, null),
            ),
            index.entries,
        )
    }

    @Test
    fun skipsRowsItCannotRead() = runTest {
        val index = LaunchSiteNameIndex.parse(
            "#launch-site-names\t1\n#source\tParaglidingEarth\n#license\tCC BY-SA 3.0\n" +
                "1\t46.0\t7.0\tch\tGood\n" +
                "2\t95.0\t7.0\tch\tLatitude out of range\n" +
                "3\tx\t7.0\tch\tNot a number\n" +
                "4\t46.0\t7.0\tch\n" +
                "\t46.0\t7.0\tch\tNo id\n" +
                "6\t46.0\t7.0\tch\t \n" +
                "7\t1e-7\t-180\t\tExponent\n",
        )

        assertEquals(listOf("1", "7"), index.entries.map { it.id })
        assertEquals(1e-7, index.entries.last().latitude)
    }

    @Test
    fun rejectsAnotherFormatOrVersion() = runTest {
        assertFailsWith<IllegalArgumentException> { LaunchSiteNameIndex.parse("") }
        assertFailsWith<IllegalArgumentException> { LaunchSiteNameIndex.parse("<!DOCTYPE html>\n") }
        assertFailsWith<IllegalArgumentException> { LaunchSiteNameIndex.parse("#launch-site-names\t2\n1\t1\t1\t\tA\n") }
    }

    @Test
    fun rejectsAnIndexWithoutSourceOrLicence() = runTest {
        assertFailsWith<IllegalArgumentException> {
            LaunchSiteNameIndex.parse("#launch-site-names\t1\n#source\tParaglidingEarth\n1\t1\t1\t\tA\n")
        }
        assertFailsWith<IllegalArgumentException> {
            LaunchSiteNameIndex.parse("#launch-site-names\t1\n#source\t\n#license\tCC BY-SA 3.0\n1\t1\t1\t\tA\n")
        }
    }

    @Test
    fun ofBuildsTheSameIndexAsTheParser() = runTest {
        val sites = listOf(
            LaunchSiteName("1", "Säntis", 47.25, 9.34, "ch"),
            LaunchSiteName("2", "Brauneck", 47.66, 11.52, null),
        )
        val built = LaunchSiteNameIndex.of(sites, LaunchSiteSnapshotAttribution("ParaglidingEarth", "CC BY-SA 3.0"))

        assertEquals(sites, built.entries)
        assertEquals(2, built.size)
        assertEquals(sites[1], built[1])
    }
}
