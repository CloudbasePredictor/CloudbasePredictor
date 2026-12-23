package com.cloudbasepredictor.ui.screens.about

import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

/** A failed fetch in the browser is no [Exception]. */
private class BrowserFetchError : Error()

class ThirdPartyLicensesTest {
    @Test
    fun noticesOfBothAppsComeBeforeThoseOfThePlatform() = runTest {
        val paragraphs = loadLicenseParagraphs { path ->
            if (path.endsWith("_platform.txt")) "Platform\n\nIts text\n" else "Common\n\nText\n"
        }

        assertEquals(listOf("Common", "Text", "Platform", "Its text"), paragraphs.getOrThrow())
    }

    @Test
    fun aFailedFileIsAResultAndNotAnException() = runTest {
        assertTrue(loadLicenseParagraphs { throw IllegalStateException("offline") }.isFailure)
        assertTrue(loadLicenseParagraphs { throw BrowserFetchError() }.isFailure)
        val secondFileFails = loadLicenseParagraphs { path ->
            check(!path.endsWith("_platform.txt"))
            "Common"
        }
        assertTrue(secondFileFails.isFailure)
    }

    @Test
    fun closingTheDialogCancelsTheLoad() = runTest {
        assertFailsWith<CancellationException> { loadLicenseParagraphs { throw CancellationException("closed") } }
    }
}
