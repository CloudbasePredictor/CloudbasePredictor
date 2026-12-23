@file:Suppress("FunctionNaming")

package com.cloudbasepredictor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.cloudbasepredictor.ui.theme.CloudbasePredictorTheme

/** Marks the center of a map that the forecast follows. */
@Composable
fun MapCrosshair(modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.width(THICKNESS).height(LENGTH).background(LineColor))
        Box(Modifier.width(LENGTH).height(THICKNESS).background(LineColor))
    }
}

private val THICKNESS = 2.dp
private val LENGTH = 20.dp
private const val LINE_ALPHA = 0.4f
private val LineColor = Color.Black.copy(alpha = LINE_ALPHA)

@Preview(showBackground = true)
@Composable
private fun MapCrosshairPreview() {
    CloudbasePredictorTheme { MapCrosshair() }
}
