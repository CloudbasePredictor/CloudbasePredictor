package com.cloudbasepredictor.data.forecast

/** True for errors that mean the runtime itself is broken; callers must rethrow these. */
internal expect fun Throwable.isFatalRuntimeError(): Boolean
