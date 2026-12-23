@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.web

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Single-line text field drawn as a native HTML input. Mobile WebKit handles native inputs reliably,
 * and the Compose text-editing subsystem stays out of the bundle. Enter calls [onSubmit], Escape
 * calls [onCancel].
 */
@Suppress("LongParameterList")
@Composable
internal expect fun WebTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier,
)
