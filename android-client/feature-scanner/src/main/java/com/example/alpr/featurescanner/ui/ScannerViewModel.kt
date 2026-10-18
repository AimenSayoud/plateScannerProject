package com.example.alpr.featurescanner.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.alpr.database.dao.ScanHistoryDao
import com.example.alpr.database.entity.ScanRecordEntity
import com.example.alpr.database.preferences.UserPreferencesRepository
import com.example.alpr.engine.PlateScanResult
import com.example.alpr.featurescanner.thermal.ScannerState
import com.example.alpr.featurescanner.thermal.ThermalStateMachine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ScannerUiState(
    val latestResult: PlateScanResult? = null,
    val fps: Int = 0,
    val latencyMs: Long = 0L,
    val scannerState: ScannerState = ScannerState.IDLE_WATCH,
    val activeRegionCode: String = "FR",
    val isAutoSaved: Boolean = false
)

class ScannerViewModel(
    private val scanHistoryDao: ScanHistoryDao,
    private val preferencesRepository: UserPreferencesRepository,
    val thermalStateMachine: ThermalStateMachine = ThermalStateMachine()
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScannerUiState())
    val uiState: StateFlow<ScannerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            preferencesRepository.userPreferencesFlow.collect { prefs ->
                _uiState.update { it.copy(activeRegionCode = prefs.selectedRegion) }
            }
        }
    }

    fun onScanResult(result: PlateScanResult?) {
        _uiState.update {
            it.copy(
                latestResult = result,
                scannerState = thermalStateMachine.currentState
            )
        }

        // Auto-save locked consensus scans to Room database
        if (result != null && result.isLockedConsensus) {
            viewModelScope.launch {
                scanHistoryDao.insertScan(
                    ScanRecordEntity(
                        plateNumber = result.plateText,
                        regionCode = result.regionCode,
                        confidence = result.confidence,
                        cropImagePath = "", // Handled by image saver
                        timestamp = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    fun onTelemetryUpdate(fps: Int, latencyMs: Long) {
        _uiState.update {
            it.copy(fps = fps, latencyMs = latencyMs, scannerState = thermalStateMachine.currentState)
        }
    }

    fun resetScanner() {
        thermalStateMachine.reset()
        _uiState.update { it.copy(latestResult = null, scannerState = ScannerState.IDLE_WATCH) }
    }
}
