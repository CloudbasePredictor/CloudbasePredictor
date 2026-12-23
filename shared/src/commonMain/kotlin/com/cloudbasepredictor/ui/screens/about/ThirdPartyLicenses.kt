@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.screens.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.data.forecast.isFatalRuntimeError
import com.cloudbasepredictor.ui.preview.LicensePreviewData
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import kotlin.coroutines.cancellation.CancellationException

/** The notices that the libraries of this app ask to be passed on; scrolls by itself. */
@Composable
fun ThirdPartyLicenses(loadError: String, retry: String, modifier: Modifier = Modifier) {
    var attempt by remember { mutableIntStateOf(0) }
    // Null while the files load, which takes a request on the web.
    var paragraphs by remember { mutableStateOf<Result<List<String>>?>(null) }
    LaunchedEffect(attempt) {
        paragraphs = loadLicenseParagraphs(::readResourceText)
    }
    paragraphs?.fold(
        onSuccess = { LicenseParagraphs(it, modifier) },
        onFailure = {
            LicenseLoadError(
                message = loadError,
                retry = retry,
                onRetry = {
                    paragraphs = null
                    attempt++
                },
                modifier = modifier,
            )
        },
    )
}

/** Reads the notices of both apps, then those of this platform. */
@Suppress("TooGenericExceptionCaught")
internal suspend fun loadLicenseParagraphs(readFile: suspend (String) -> String): Result<List<String>> =
    try {
        Result.success(LICENSE_FILES.flatMap { readFile(it).trim().split("\n\n") })
    } catch (exception: CancellationException) {
        throw exception
    } catch (failure: Throwable) {
        // A failed browser fetch is an Error, not an Exception.
        if (failure.isFatalRuntimeError()) throw failure
        Result.failure(failure)
    }

/** Reads a file of the shared resources, on the web with a request that may fail. */
internal expect suspend fun readResourceText(path: String): String

@Composable
private fun LicenseLoadError(message: String, retry: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(text = message, style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onRetry) { Text(retry) }
    }
}

@Composable
private fun LicenseParagraphs(paragraphs: List<String>, modifier: Modifier = Modifier) {
    LazyColumn(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(paragraphs) { paragraph ->
            Text(text = paragraph, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** The second file has the same name but other content on each platform. */
private val LICENSE_FILES = listOf("files/third_party_licenses.txt", "files/third_party_licenses_platform.txt")

@Preview(showBackground = true, widthDp = 320)
@Composable
private fun LicenseParagraphsPreview() {
    CloudbasePredictorTheme {
        LicenseParagraphs(LicensePreviewData.paragraphs)
    }
}

@Preview(showBackground = true, widthDp = 320)
@Composable
private fun LicenseLoadErrorPreview() {
    CloudbasePredictorTheme {
        LicenseLoadError(LicensePreviewData.LOAD_ERROR, LicensePreviewData.RETRY, onRetry = {})
    }
}
