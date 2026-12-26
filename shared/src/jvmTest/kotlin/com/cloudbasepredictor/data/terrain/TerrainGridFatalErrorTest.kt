package com.cloudbasepredictor.data.terrain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** Only the JVM and Android have errors that are thrown on. */
class TerrainGridFatalErrorTest {
    @Test
    fun aCellThatEndedWithAnErrorIsLoadedAgain() = runTest {
        var loads = 0
        val grid = TerrainGrid(
            source = {
                loads++
                throw OutOfMemoryError("test")
            },
            scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler)),
        )

        repeat(2) { assertFailsWith<OutOfMemoryError> { grid.heightsAround(46.5, 7.5) } }

        assertEquals(2, loads)
    }
}
