package com.example.alpr.engine.ocr

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PlateOcrDecodersTest {

    private val alphabet = "AB1_"

    private fun oneHot(vararg picks: Pair<Int, Float>): FloatArray {
        val out = FloatArray(picks.size * alphabet.length) { 0.01f }
        picks.forEachIndexed { slot, (idx, p) -> out[slot * alphabet.length + idx] = p }
        return out
    }

    @Test
    fun fixedSlotDropsPadAndKeepsConfidences() {
        val probs = oneHot(0 to 0.9f, 2 to 0.8f, 3 to 0.99f, 1 to 0.7f)
        val p = decodeFixedSlot(probs, maxSlots = 4, alphabet = alphabet, padChar = '_')
        assertEquals("A1B", p.text)
        assertArrayEquals(floatArrayOf(0.9f, 0.8f, 0.7f), p.charConfidences, 1e-6f)
        assertEquals(0.8f, p.meanConfidence, 1e-6f)
    }

    @Test
    fun ctcCollapsesRepeatsAndDropsBlanks() {
        val dict = listOf("<blank>", "A", "B")
        // time steps: A A blank A B B -> "AAB"
        val picks = intArrayOf(1, 1, 0, 1, 2, 2)
        val probs = FloatArray(picks.size * dict.size) { 0.05f }
        picks.forEachIndexed { t, idx -> probs[t * dict.size + idx] = 0.9f }
        assertEquals("AAB", decodeCtcGreedy(probs, picks.size, dict).text)
    }

    @Test
    fun emptyPredictionHasZeroConfidence() {
        val p = decodeFixedSlot(oneHot(3 to 0.99f, 3 to 0.99f), maxSlots = 2, alphabet = alphabet, padChar = '_')
        assertEquals("", p.text)
        assertEquals(0f, p.meanConfidence, 0f)
    }
}
