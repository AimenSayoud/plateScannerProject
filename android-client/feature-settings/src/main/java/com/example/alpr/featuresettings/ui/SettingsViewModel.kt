package com.example.alpr.featuresettings.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.alpr.database.preferences.PerformanceMode
import com.example.alpr.database.preferences.UserPreferences
import com.example.alpr.database.preferences.UserPreferencesRepository
import com.example.alpr.database.storage.ActiveLearningCollector
import com.example.alpr.database.storage.ScanRetention
import com.example.alpr.featuresettings.SupportedRegions
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val preferencesRepository: UserPreferencesRepository,
    private val hardCases: ActiveLearningCollector,
    private val retention: ScanRetention,
    regions: SupportedRegions
) : ViewModel() {

    val availableRegions: List<String> = regions.codes

    val userPreferences: StateFlow<UserPreferences?> = preferencesRepository.userPreferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _hardCaseCount = MutableStateFlow(0)
    val hardCaseCount: StateFlow<Int> = _hardCaseCount.asStateFlow()

    init {
        refreshHardCaseCount()
    }

    fun onRegionSelected(regionCode: String) = viewModelScope.launch { preferencesRepository.setSelectedRegion(regionCode) }

    fun onPerformanceModeSelected(mode: PerformanceMode) = viewModelScope.launch { preferencesRepository.setPerformanceMode(mode) }

    fun onActiveLearningToggled(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setActiveLearningEnabled(enabled) }

    fun onHapticFeedbackToggled(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setSoundFeedbackEnabled(enabled) }

    fun onDebugTelemetryToggled(enabled: Boolean) = viewModelScope.launch { preferencesRepository.setShowDebugTelemetry(enabled) }

    fun onRetentionSelected(days: Int) = viewModelScope.launch { preferencesRepository.setRetentionDays(days) }

    fun clearHardCases() = viewModelScope.launch(Dispatchers.IO) {
        hardCases.clear()
        refreshHardCaseCount()
    }

    fun deleteAllScans() = viewModelScope.launch(Dispatchers.IO) { retention.deleteEverything() }

    private fun refreshHardCaseCount() = viewModelScope.launch(Dispatchers.IO) { _hardCaseCount.value = hardCases.count() }
}
