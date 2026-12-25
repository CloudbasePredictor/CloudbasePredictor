package com.cloudbasepredictor.data.foehn

import com.cloudbasepredictor.data.preferences.UserPreferences
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.StateFlow

/** The setting "Show foehn in the Alps". */
interface FoehnDisplayRepository {
    val showFoehn: StateFlow<Boolean>

    fun setShowFoehn(showFoehn: Boolean)
}

@SingleIn(AppScope::class)
class SharedPrefsFoehnDisplayRepository @Inject constructor(
    private val preferences: UserPreferences,
) : FoehnDisplayRepository {
    override val showFoehn: StateFlow<Boolean> = preferences.showFoehn

    override fun setShowFoehn(showFoehn: Boolean) = preferences.setShowFoehn(showFoehn)
}
