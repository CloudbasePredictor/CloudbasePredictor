@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
// Detekt cannot see parameters referenced from Kotlin/Wasm js(...) bodies.
@file:Suppress("FunctionNaming", "UnusedParameter")

package com.cloudbasepredictor.web

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.HtmlElementView
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme
import com.cloudbasepredictor.web.preview.WebPreviewData
import kotlin.js.JsAny
import kotlinx.browser.document
import org.w3c.dom.HTMLInputElement

@OptIn(ExperimentalComposeUiApi::class)
@Suppress("LongParameterList")
@Composable
internal actual fun WebTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier,
) {
    val currentOnValueChange = rememberUpdatedState(onValueChange)
    val currentOnSubmit = rememberUpdatedState(onSubmit)
    val currentOnCancel = rememberUpdatedState(onCancel)
    val textColor = MaterialTheme.colorScheme.onSurface.toCss()
    val borderColor = MaterialTheme.colorScheme.outline.toCss()
    val focusColor = MaterialTheme.colorScheme.primary.toCss()
    HtmlElementView(
        modifier = modifier,
        factory = {
            (document.createElement("input") as HTMLInputElement).apply {
                type = "text"
                className = "cloudbase-text-field"
                autocomplete = "off"
                maxLength = MAX_NAME_LENGTH
                addEventListener("input", { currentOnValueChange.value(this.value) })
                addEventListener("keydown", { event ->
                    when (textFieldKey(event)) {
                        "Enter" -> currentOnSubmit.value()
                        "Escape" -> currentOnCancel.value()
                    }
                })
            }
        },
        update = { input ->
            if (input.value != value) input.value = value
            input.setAttribute("aria-label", label)
            input.style.setProperty("--field-text", textColor)
            input.style.setProperty("--field-border", borderColor)
            input.style.setProperty("--field-focus", focusColor)
        },
        onReset = null,
    )
}

// Enter that only confirms an input-method composition must not submit the form.
private fun textFieldKey(event: JsAny): String = js("event.isComposing ? '' : event.key")

private fun Color.toCss(): String =
    "#" + (toArgb() and RGB_MASK).toString(HEX_RADIX).padStart(RGB_HEX_DIGITS, '0')

private const val MAX_NAME_LENGTH = 80
private const val RGB_MASK = 0xFFFFFF
private const val HEX_RADIX = 16
private const val RGB_HEX_DIGITS = 6

@Preview
@Composable
private fun WebTextFieldPreview() {
    CloudbasePredictorTheme {
        WebTextField(
            value = WebPreviewData.favoritePlaces.first().name,
            onValueChange = {},
            label = "Name",
            onSubmit = {},
            onCancel = {},
            modifier = Modifier.fillMaxWidth().height(48.dp),
        )
    }
}
