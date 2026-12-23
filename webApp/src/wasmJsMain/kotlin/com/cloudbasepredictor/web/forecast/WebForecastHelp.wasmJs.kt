@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
// Detekt cannot see parameters referenced from Kotlin/Wasm js(...) bodies.
@file:Suppress("UnusedParameter")

package com.cloudbasepredictor.web.forecast

internal actual fun formatLocalDateTime(timestampMillis: Long): String = formatDateTime(timestampMillis.toDouble())

private fun formatDateTime(timestampMillis: Double): String = js(
    """
    (function() {
      var d = new Date(timestampMillis);
      var two = function(n) { return String(n).padStart(2, '0'); };
      return two(d.getDate()) + '.' + two(d.getMonth() + 1) + '.' + d.getFullYear() + ' ' +
        (d.getHours() % 12 || 12) + ':' + two(d.getMinutes()) + (d.getHours() < 12 ? 'AM' : 'PM');
    })()
    """,
)
