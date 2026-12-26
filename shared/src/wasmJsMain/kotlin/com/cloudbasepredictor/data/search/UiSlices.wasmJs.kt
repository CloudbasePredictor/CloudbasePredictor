package com.cloudbasepredictor.data.search

import kotlinx.coroutines.delay

// A timer gives the browser a task boundary: it draws and handles input before the work resumes. `delay(0)`
// would not suspend, and a `yield()` may resume within the same browser task.
internal actual suspend fun yieldToUi() = delay(1)
