package com.cloudbasepredictor.ui.panes

import android.view.PointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW
import android.view.PointerIcon.TYPE_VERTICAL_DOUBLE_ARROW
import androidx.compose.ui.input.pointer.PointerIcon

internal actual fun paneResizeIcon(isSideBySide: Boolean): PointerIcon =
    PointerIcon(if (isSideBySide) TYPE_HORIZONTAL_DOUBLE_ARROW else TYPE_VERTICAL_DOUBLE_ARROW)
