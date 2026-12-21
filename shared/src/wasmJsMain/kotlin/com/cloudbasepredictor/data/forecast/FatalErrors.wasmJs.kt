package com.cloudbasepredictor.data.forecast

// Wasm has no catchable error that marks a broken runtime; failed browser fetches arrive as plain Errors.
internal actual fun Throwable.isFatalRuntimeError(): Boolean = false
