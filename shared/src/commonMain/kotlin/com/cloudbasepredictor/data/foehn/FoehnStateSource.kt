package com.cloudbasepredictor.data.foehn

import kotlinx.coroutines.flow.Flow

/** Where the screens get the foehn at a place from: null outside the region or while it is not shown. */
fun interface FoehnStateSource {
    fun observe(latitude: Double, longitude: Double): Flow<FoehnState?>
}
