package com.example.alpr.featurescanner.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.alpr.database.dao.ScanHistoryDao
import com.example.alpr.database.entity.ScanRecordEntity
import com.example.alpr.database.preferences.PerformanceMode
import com.example.alpr.database.preferences.UserPreferences
import com.example.alpr.database.preferences.UserPreferencesRepository
import com.example.alpr.database.storage.ActiveLearningCollector
import com.example.alpr.database.storage.PlateCropStore
import com.example.alpr.engine.AlprEngine
import com.example.alpr.featurescanner.camera.FrameOutcome
import com.example.alpr.featurescanner.camera.PlateFrameAnalyzer
import com.example.alpr.featurescanner.engine.AlprEngineSource
import com.example.alpr.featurescanner.thermal.ScannerState
import com.example.alpr.featurescanner.thermal.ThermalStateMachine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject

sealed interface EngineStatus {
    data object Loading : EngineStatus
    data class Ready(val engine: AlprEngine, val modelQuality: Map<String, String>) : EngineStatus
    data class Failed(val message: String) : EngineStatus
}

data class ScannerUiState(
    val engine: EngineStatus = EngineStatus.Loading,
    val regionCode: String = "DZ",
    val scannerState: ScannerState = ScannerState.IDLE_WATCH,
    val fps: Int = 0,
    val latencyMs: Long = 0,
    val lastFrame: FrameOutcome? = null,
    val lockedPlate: String? = null,
    val lockedConfidence: Float = 0f,
    val lockedCropJpeg: ByteArray? = null,
    val torchOn: Boolean = false,
    val showDebugTelemetry: Boolean = false
)

@HiltViewModel
class ScannerViewModel @Inject constructor(
    private val engineSource: AlprEngineSource,
    private val dao: ScanHistoryDao,
    private val preferences: UserPreferencesRepository,
    private val crops: PlateCropStore,
    private val hardCases: ActiveLearningCollector
) : ViewModel() {

    companion object {
        /** A plate locked again within this window is not saved twice. */
        val DUPLICATE_WINDOW_MS = TimeUnit.SECONDS.toMillis(10)
    }

    private val _state = MutableStateFlow(ScannerUiState())
    val state: StateFlow<ScannerUiState> = _state.asStateFlow()

    /** One event per newly saved plate (for haptics / sound). */
    private val _locks = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val locks: SharedFlow<String> = _locks

    @Volatile
    private var prefs: UserPreferences? = null
    private var thermal = ThermalStateMachine()
    private var framesThisSecond = 0
    private var secondStartMs = 0L

    init {
        viewModelScope.launch {
            preferences.userPreferencesFlow.collect { p ->
                prefs = p
                thermal = thermalFor(p.performanceMode)
                _state.update { it.copy(regionCode = p.selectedRegion, showDebugTelemetry = p.showDebugTelemetry) }
            }
        }
        viewModelScope.launch {
            val status = withContext(Dispatchers.Default) {
                try {
                    EngineStatus.Ready(engineSource.get(), engineSource.modelQuality())
                } catch (e: Exception) {
                    EngineStatus.Failed(e.message ?: e.javaClass.simpleName)
                }
            }
            _state.update { it.copy(engine = status) }
        }
    }

    /** Creates the CameraX analyzer once the engine is ready. */
    fun createAnalyzer(engine: AlprEngine) = PlateFrameAnalyzer(
        coordinator = engine.coordinator,
        thermal = thermal,
        regionCode = { _state.value.regionCode },
        captureCrop = { locked, confidence -> locked || (prefs?.activeLearningEnabled == true && hardCases.isHardCase(confidence)) },
        onOutcome = ::onFrame
    )

    fun setTorch(on: Boolean) = _state.update { it.copy(torchOn = on) }

    fun dismissLock() = _state.update { it.copy(lockedPlate = null, lockedConfidence = 0f, lockedCropJpeg = null) }

    private fun onFrame(outcome: FrameOutcome) {
        val now = System.currentTimeMillis()
        framesThisSecond++
        val fps = if (now - secondStartMs >= 1000) {
            framesThisSecond.also { framesThisSecond = 0; secondStartMs = now }
        } else {
            _state.value.fps
        }
        _state.update {
            it.copy(fps = fps, latencyMs = outcome.analysisTimeMs, lastFrame = outcome, scannerState = thermal.currentState)
        }

        val result = outcome.result ?: return
        val jpeg = result.cropJpeg
        if (result.isLocked) {
            viewModelScope.launch(Dispatchers.IO) { saveLock(result.plateText, result.regionCode, result.ocrConfidence, jpeg, now) }
        } else if (jpeg != null && prefs?.activeLearningEnabled == true) {
            val corners = outcome.cornersInFrame ?: return
            val flat = FloatArray(8) { i -> (if (i % 2 == 0) corners[i / 2].x else corners[i / 2].y).toFloat() }
            viewModelScope.launch(Dispatchers.IO) {
                hardCases.collect(jpeg, result.rawOcrText, result.ocrConfidence, result.regionCode, flat, now)
            }
        }
    }

    private suspend fun saveLock(plate: String, region: String, confidence: Float, jpeg: ByteArray?, now: Long) {
        _state.update {
            it.copy(
                lockedPlate = plate,
                lockedConfidence = confidence,
                lockedCropJpeg = jpeg ?: it.lockedCropJpeg
            )
        }
        if (dao.findRecent(plate, now - DUPLICATE_WINDOW_MS) != null) return
        val path = jpeg?.let { crops.save(it, now, plate).absolutePath }
        dao.insertScan(ScanRecordEntity(plateNumber = plate, regionCode = region, confidence = confidence, cropImagePath = path, timestamp = now))
        if (prefs?.soundFeedbackEnabled != false) _locks.emit(plate)
    }

    private fun thermalFor(mode: PerformanceMode) = when (mode) {
        PerformanceMode.HIGH_ACCURACY -> ThermalStateMachine(idleIntervalMs = 66, burstIntervalMs = 0)
        PerformanceMode.BALANCED -> ThermalStateMachine(idleIntervalMs = 125, burstIntervalMs = 30)
        PerformanceMode.BATTERY_SAVER -> ThermalStateMachine(idleIntervalMs = 250, burstIntervalMs = 100)
    }
}
