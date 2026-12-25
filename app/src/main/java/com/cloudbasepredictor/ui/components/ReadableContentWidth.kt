package com.cloudbasepredictor.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The widest that text and controls of a page or card get on a tablet, so lines stay readable. */
val ReadableContentMaxWidth = 600.dp

/** Fills the width up to [ReadableContentMaxWidth] and stands in the middle of a wider window. */
fun Modifier.readableContentWidth(): Modifier =
    wrapContentWidth(Alignment.CenterHorizontally)
        .widthIn(max = ReadableContentMaxWidth)
        .fillMaxWidth()
