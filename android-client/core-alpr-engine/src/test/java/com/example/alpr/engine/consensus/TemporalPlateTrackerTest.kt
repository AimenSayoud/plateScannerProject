package com.example.alpr.engine.consensus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TemporalPlateTrackerTest {

    private val plateA = PlateBox(100.0, 150.0, 280.0, 200.0)
    private val plateB = PlateBox(400.0, 150.0, 560.0, 200.0)

    private fun confs(n: Int, c: Float) = FloatArray(n) { c }

    @Test
    fun glareMisreadIsOutvoted() {
        val t = TemporalPlateTracker()
        assertNull(t.addObservationAndEvaluate("AB123CD", 0.90f, confs(7, 0.90f), plateA, 100))
        assertNull(t.addObservationAndEvaluate("A8123CD", 0.65f, floatArrayOf(0.9f, 0.45f, 0.9f, 0.9f, 0.9f, 0.9f, 0.9f), plateA, 133))
        assertEquals("AB123CD", t.addObservationAndEvaluate("AB123CD", 0.92f, confs(7, 0.92f), plateA, 166))
    }

    @Test
    fun needsMinimumConsensusFrames() {
        val t = TemporalPlateTracker(minConsensusFrames = 3)
        assertNull(t.addObservationAndEvaluate("AB123CD", 0.95f, confs(7, 0.95f), plateA, 0))
        assertNull(t.addObservationAndEvaluate("AB123CD", 0.95f, confs(7, 0.95f), plateA, 30))
    }

    @Test
    fun staleReadingsAreEvicted() {
        val t = TemporalPlateTracker()
        t.addObservationAndEvaluate("AB123CD", 0.95f, confs(7, 0.95f), plateA, 0)
        t.addObservationAndEvaluate("AB123CD", 0.95f, confs(7, 0.95f), plateA, 10)
        // 1,300 ms later the first two readings are too old to count
        assertNull(t.addObservationAndEvaluate("AB123CD", 0.95f, confs(7, 0.95f), plateA, 1310))
    }

    @Test
    fun differentPlateRestartsTheWindow() {
        val t = TemporalPlateTracker()
        t.addObservationAndEvaluate("AB123CD", 0.95f, confs(7, 0.95f), plateA, 0)
        t.addObservationAndEvaluate("AB123CD", 0.95f, confs(7, 0.95f), plateA, 30)
        // A non-overlapping box is another car: its first reading must not complete plate A's vote
        assertNull(t.addObservationAndEvaluate("XY987ZW", 0.95f, confs(7, 0.95f), plateB, 60))
        assertNull(t.addObservationAndEvaluate("XY987ZW", 0.95f, confs(7, 0.95f), plateB, 90))
        assertEquals("XY987ZW", t.addObservationAndEvaluate("XY987ZW", 0.95f, confs(7, 0.95f), plateB, 120))
    }

    @Test
    fun lowConfidenceFramesAreIgnored() {
        val t = TemporalPlateTracker()
        repeat(5) { i -> assertNull(t.addObservationAndEvaluate("AB123CD", 0.40f, confs(7, 0.40f), plateA, i * 30L)) }
    }

    @Test
    fun consensusBelowThresholdDoesNotLock() {
        val t = TemporalPlateTracker(minConfidenceThreshold = 0.78f)
        repeat(4) { i -> t.addObservationAndEvaluate("AB123CD", 0.60f, confs(7, 0.60f), plateA, i * 30L) }
        assertNull(t.addObservationAndEvaluate("AB123CD", 0.60f, confs(7, 0.60f), plateA, 150))
    }

    @Test
    fun resetClearsTheWindow() {
        val t = TemporalPlateTracker()
        t.addObservationAndEvaluate("AB123CD", 0.95f, confs(7, 0.95f), plateA, 0)
        t.addObservationAndEvaluate("AB123CD", 0.95f, confs(7, 0.95f), plateA, 30)
        t.reset()
        assertNull(t.addObservationAndEvaluate("AB123CD", 0.95f, confs(7, 0.95f), plateA, 60))
    }

    @Test
    fun iouOfOverlappingBoxes() {
        assertEquals(1.0, plateA.iou(plateA), 1e-9)
        assertEquals(0.0, plateA.iou(plateB), 1e-9)
        assertEquals(1.0 / 3.0, PlateBox(0.0, 0.0, 2.0, 1.0).iou(PlateBox(1.0, 0.0, 3.0, 1.0)), 1e-9)
    }
}
