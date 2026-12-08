package com.example.alpr.engine.consensus

/**
 * Multi-frame temporal consensus tracker.
 * Accumulates per-character confidence over a sliding window so a transient misread
 * (motion blur, glare) is outvoted by the surrounding frames. Readings are tied to one plate:
 * when the detected box no longer overlaps the previous one, the window restarts.
 */
class TemporalPlateTracker(
    private val windowSize: Int = 5,
    private val minConsensusFrames: Int = 3,
    private val minConfidenceThreshold: Float = 0.78f,
    private val maxObservationAgeMs: Long = 1200L,
    private val minSamePlateIou: Double = 0.3,
    private val minTextLength: Int = 4,
    private val minFrameConfidence: Float = 0.50f
) {
    private class FrameObservation(
        val text: String,
        val confidence: Float,
        val charConfs: FloatArray,
        val box: PlateBox?,
        val timestampMs: Long
    )

    private val buffer = ArrayDeque<FrameObservation>(windowSize)

    /**
     * Adds one OCR reading and returns the consensus plate once enough agreeing,
     * confident frames have been seen for the same plate; null otherwise.
     */
    @Synchronized
    fun addObservationAndEvaluate(
        rawText: String,
        meanConf: Float,
        charConfs: FloatArray,
        box: PlateBox? = null,
        nowMs: Long = System.currentTimeMillis()
    ): String? {
        while (buffer.isNotEmpty() && nowMs - buffer.first().timestampMs > maxObservationAgeMs) {
            buffer.removeFirst()
        }

        val previousBox = buffer.lastOrNull()?.box
        if (box != null && previousBox != null && box.iou(previousBox) < minSamePlateIou) {
            buffer.clear()
        }

        if (rawText.length < minTextLength || meanConf < minFrameConfidence) return null

        if (buffer.size == windowSize) buffer.removeFirst()
        buffer.addLast(FrameObservation(rawText, meanConf, charConfs, box, nowMs))

        if (buffer.size < minConsensusFrames) return null

        // Step 1: the dominant string length across the window
        val dominantLength = buffer.groupingBy { it.text.length }
            .eachCount()
            .maxByOrNull { it.value }
            ?.takeIf { it.value >= minConsensusFrames }
            ?.key ?: return null

        val matchingFrames = buffer.filter { it.text.length == dominantLength }

        // Step 2: confidence-weighted vote for each character slot
        val consensus = StringBuilder(dominantLength)
        var totalWinningScore = 0f
        for (slot in 0 until dominantLength) {
            val charWeights = HashMap<Char, Float>()
            for (obs in matchingFrames) {
                val weight = if (slot < obs.charConfs.size) obs.charConfs[slot] else obs.confidence
                charWeights.merge(obs.text[slot], weight, Float::plus)
            }
            val winner = charWeights.maxByOrNull { it.value } ?: return null
            consensus.append(winner.key)
            totalWinningScore += winner.value / matchingFrames.size
        }

        return consensus.toString().takeIf { totalWinningScore / dominantLength >= minConfidenceThreshold }
    }

    @Synchronized
    fun reset() = buffer.clear()
}
