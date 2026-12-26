package com.cloudbasepredictor.ui.screens.about

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudbasepredictor.data.remote.OpenMeteoCallBudget
import com.cloudbasepredictor.data.remote.OpenMeteoUsage
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesIntoMap
import dev.zacsweers.metro.Inject
import dev.zacsweers.metrox.viewmodel.ViewModelKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@ContributesIntoMap(AppScope::class)
@ViewModelKey
class AboutViewModel @Inject constructor(budget: OpenMeteoCallBudget) : ViewModel() {
    private val _openMeteoUsage = MutableStateFlow<OpenMeteoUsage?>(null)

    /** As it was when the screen opened; null until it is read. */
    val openMeteoUsage: StateFlow<OpenMeteoUsage?> = _openMeteoUsage.asStateFlow()

    init {
        viewModelScope.launch { _openMeteoUsage.value = budget.usage() }
    }
}
