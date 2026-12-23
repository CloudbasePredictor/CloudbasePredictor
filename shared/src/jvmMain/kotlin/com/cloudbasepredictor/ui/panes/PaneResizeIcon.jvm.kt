package com.cloudbasepredictor.ui.panes

import androidx.compose.ui.input.pointer.PointerIcon
import java.awt.Cursor

internal actual fun paneResizeIcon(isSideBySide: Boolean): PointerIcon =
    PointerIcon(Cursor(if (isSideBySide) Cursor.E_RESIZE_CURSOR else Cursor.N_RESIZE_CURSOR))
