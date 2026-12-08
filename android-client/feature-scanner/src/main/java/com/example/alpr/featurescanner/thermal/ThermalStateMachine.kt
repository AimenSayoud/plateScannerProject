package com.example.alpr.featurescanner.thermal

/**
 * Operating power states for adaptive ALPR camera inference.
 */
enum class ScannerState {
    /** Low power sampling mode (~8 FPS, 125 ms interval) when no candidate plate is in reticle. */
    IDLE_WATCH,

    /** High performance inference mode (~30-45 FPS, 22-33 ms interval) when plate is actively detected. */
    ACTIVE_BURST,

    /** Thermal & battery cooldown pause (1,500 ms) triggered immediately after successful consensus lock. */
    COOLDOWN_LOCK
}

/**
 * 3-State Adaptive Frame-Rate & Thermal State Machine.
 * Balances real-time responsiveness with battery preservation and device thermal throttling prevention.
 */
class ThermalStateMachine(
    private val idleIntervalMs: Long = 125L,       // ~8 FPS
    private val burstIntervalMs: Long = 30L,       // ~33 FPS
    private val cooldownDurationMs: Long = 1500L,  // 1.5s post-lock pause
    private val idleTimeoutFrames: Int = 15        // Consecutive misses before dropping to IDLE_WATCH
) {
    var currentState: ScannerState = ScannerState.IDLE_WATCH
        private set

    /** Null until the first frame is evaluated. */
    private var lastProcessedTimestampMs: Long? = null
    private var lockTimestampMs: Long = 0L
    private var consecutiveMisses: Int = 0

    /**
     * Determines whether the current camera frame should be processed by the neural engine.
     */
    @Synchronized
    fun shouldProcessFrame(nowMs: Long = System.currentTimeMillis()): Boolean {
        return when (currentState) {
            ScannerState.COOLDOWN_LOCK -> {
                if (nowMs - lockTimestampMs >= cooldownDurationMs) {
                    currentState = ScannerState.IDLE_WATCH
                    consecutiveMisses = 0
                    true
                } else {
                    false
                }
            }
            ScannerState.IDLE_WATCH -> {
                lastProcessedTimestampMs.let { it == null || nowMs - it >= idleIntervalMs }
            }
            ScannerState.ACTIVE_BURST -> {
                lastProcessedTimestampMs.let { it == null || nowMs - it >= burstIntervalMs }
            }
        }
    }

    /**
     * Updates state machine based on the outcome of the frame evaluation.
     */
    @Synchronized
    fun onFrameEvaluated(hasDetection: Boolean, isLockedConsensus: Boolean, nowMs: Long = System.currentTimeMillis()) {
        lastProcessedTimestampMs = nowMs

        if (isLockedConsensus) {
            currentState = ScannerState.COOLDOWN_LOCK
            lockTimestampMs = nowMs
            consecutiveMisses = 0
            return
        }

        when (currentState) {
            ScannerState.IDLE_WATCH -> {
                if (hasDetection) {
                    currentState = ScannerState.ACTIVE_BURST
                    consecutiveMisses = 0
                }
            }
            ScannerState.ACTIVE_BURST -> {
                if (hasDetection) {
                    consecutiveMisses = 0
                } else {
                    consecutiveMisses++
                    if (consecutiveMisses >= idleTimeoutFrames) {
                        currentState = ScannerState.IDLE_WATCH
                    }
                }
            }
            ScannerState.COOLDOWN_LOCK -> {
                // Handled in shouldProcessFrame upon timeout expiration
            }
        }
    }

    @Synchronized
    fun reset() {
        currentState = ScannerState.IDLE_WATCH
        lastProcessedTimestampMs = null
        lockTimestampMs = 0L
        consecutiveMisses = 0
    }
}
