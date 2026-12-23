package com.cloudbasepredictor.ui.screens.about

import com.cloudbasepredictor.shared.generated.resources.Res

internal actual suspend fun readResourceText(path: String): String = Res.readBytes(path).decodeToString()
