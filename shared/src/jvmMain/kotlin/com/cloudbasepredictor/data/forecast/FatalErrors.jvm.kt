package com.cloudbasepredictor.data.forecast

internal actual fun Throwable.isFatalRuntimeError(): Boolean = this is VirtualMachineError
