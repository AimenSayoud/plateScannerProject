package com.example.alpr.featuresettings.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.alpr.database.preferences.PerformanceMode
import com.example.alpr.database.preferences.UserPreferences
import com.example.alpr.database.preferences.UserPreferencesRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val preferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val userPreferences: StateFlow<UserPreferences> = preferencesRepository.userPreferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = UserPreferences(
                selectedRegion = "FR",
                performanceMode = PerformanceMode.BALANCED,
                activeLearningEnabled = true,
                soundFeedbackEnabled = true
            )
        )

    fun onRegionSelected(regionCode: String) {
        viewModelScope.launch {
            preferencesRepository.setSelectedRegion(regionCode)
        }
    }

    fun onPerformanceModeSelected(mode: PerformanceMode) {
        viewModelScope.launch {
            preferencesRepository.setPerformanceMode(mode)
        }
    }

    fun onActiveLearningToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setActiveLearningEnabled(enabled)
        }
    }

    fun onSoundFeedbackToggled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setSoundFeedbackEnabled(enabled)
        }
    }
}
