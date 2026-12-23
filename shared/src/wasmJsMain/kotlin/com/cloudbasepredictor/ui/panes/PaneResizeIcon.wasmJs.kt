package com.cloudbasepredictor.ui.panes

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.fromKeyword

@OptIn(ExperimentalComposeUiApi::class)
internal actual fun paneResizeIcon(isSideBySide: Boolean): PointerIcon =
    PointerIcon.fromKeyword(if (isSideBySide) "col-resize" else "row-resize")
