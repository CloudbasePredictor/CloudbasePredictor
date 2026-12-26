package com.cloudbasepredictor.data.search

import kotlinx.coroutines.yield

internal actual suspend fun yieldToUi() = yield()
