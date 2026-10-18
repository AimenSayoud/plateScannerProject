package com.example.alpr.engine.consensus

/**
 * Multi-frame video temporal consensus tracker.
 * Solves transient motion blur, headlight/sun glare, and hand jitter by accumulating
 * per-character confidence scores across a sliding ring buffer.
 */
class TemporalPlateTracker(
    private val windowSize: Int = 5,
    private val minConsensusFrames: Int = 3,
    private val minConfidenceThreshold: Float = 0.78f
) {
    private data class FrameObservation(
        val text: String,
        val confidence: Float,
        val charConfs: FloatArray,
        val timestampMs: Long
    )

    private val buffer = ArrayDeque<FrameObservation>(windowSize)

    @Synchronized
    fun addObservationAndEvaluate(
        rawText: String,
        meanConf: Float,
        charConfs: FloatArray,
        nowMs: Long = System.currentTimeMillis()
    ): String? {
        // Evict stale readings older than 1,200 ms (e.g., camera pointed at a different car)
        while (buffer.isNotEmpty() && (nowMs - buffer.first().timestampMs) > 1200L) {
            buffer.removeFirst()
        }

        if (rawText.length < 4 || meanConf < 0.50f) return null

        if (buffer.size == windowSize) {
            buffer.removeFirst()
        }
        buffer.addLast(FrameObservation(rawText, meanConf, charConfs, nowMs))

        if (buffer.size < minConsensusFrames) return null

        // Step 1: Find the dominant string length across the sliding window
        val dominantLength = buffer.groupingBy { it.text.length }
            .eachCount()
            .maxByOrNull { it.value }
            ?.takeIf { it.value >= minConsensusFrames }
            ?.key ?: return null

        val matchingFrames = buffer.filter { it.text.length == dominantLength }

        // Step 2: Confidence-weighted voting for each character slot 0 until dominantLength
        val consensusBuilder = StringBuilder(dominantLength)
        var totalWinningScore = 0f

        for (slot in 0 until dominantLength) {
            val charWeights = mutableMapOf<Char, Float>()
            for (obs in matchingFrames) {
                val ch = obs.text[slot]
                val weight = if (slot < obs.charConfs.size) obs.charConfs[slot] else obs.confidence
                charWeights[ch] = (charWeights[ch] ?: 0f) + weight
            }

            val winner = charWeights.maxByOrNull { it.value } ?: return null
            consensusBuilder.append(winner.key)
            totalWinningScore += (winner.value / matchingFrames.size)
        }

        val finalMeanScore = totalWinningScore / dominantLength
        return if (finalMeanScore >= minConfidenceThreshold) {
            consensusBuilder.toString()
        } else {
            null
        }
    }

    @Synchronized
    fun reset() = buffer.clear()
}
