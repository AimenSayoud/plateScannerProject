package com.example.alpr.featurescanner

import com.example.alpr.featurescanner.thermal.ScannerState
import com.example.alpr.featurescanner.thermal.ThermalStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalStateMachineTest {

    @Test
    fun idleSamplesSlowlyUntilAPlateAppears() {
        val fsm = ThermalStateMachine(idleIntervalMs = 125, burstIntervalMs = 30)
        assertTrue(fsm.shouldProcessFrame(0))
        fsm.onFrameEvaluated(hasDetection = false, isLockedConsensus = false, nowMs = 0)
        assertFalse(fsm.shouldProcessFrame(100))
        assertTrue(fsm.shouldProcessFrame(125))
        fsm.onFrameEvaluated(hasDetection = true, isLockedConsensus = false, nowMs = 125)
        assertEquals(ScannerState.ACTIVE_BURST, fsm.currentState)
        assertTrue(fsm.shouldProcessFrame(155))
    }

    @Test
    fun lockCoolsDownThenReturnsToIdle() {
        val fsm = ThermalStateMachine(cooldownDurationMs = 1500)
        fsm.onFrameEvaluated(hasDetection = true, isLockedConsensus = true, nowMs = 1000)
        assertEquals(ScannerState.COOLDOWN_LOCK, fsm.currentState)
        assertFalse(fsm.shouldProcessFrame(2000))
        assertTrue(fsm.shouldProcessFrame(2500))
        assertEquals(ScannerState.IDLE_WATCH, fsm.currentState)
    }

    @Test
    fun burstFallsBackToIdleAfterMisses() {
        val fsm = ThermalStateMachine(idleTimeoutFrames = 3)
        fsm.onFrameEvaluated(true, false, 0)
        repeat(3) { fsm.onFrameEvaluated(false, false, 30L * (it + 1)) }
        assertEquals(ScannerState.IDLE_WATCH, fsm.currentState)
    }
}
