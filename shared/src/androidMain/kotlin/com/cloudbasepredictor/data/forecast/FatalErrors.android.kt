package com.cloudbasepredictor.data.forecast

// Android reports a failed request as an Exception, so every Error is a defect for the crash report.
internal actual fun Throwable.isFatalRuntimeError(): Boolean = this is Error
