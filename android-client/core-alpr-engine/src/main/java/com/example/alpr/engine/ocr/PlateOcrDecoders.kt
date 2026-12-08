package com.example.alpr.engine.ocr

/** Decoded OCR line: text plus the probability of each emitted character. */
class OcrPrediction(val text: String, val charConfidences: FloatArray) {
    val meanConfidence: Float
        get() = if (charConfidences.isEmpty()) 0f else charConfidences.average().toFloat()
}

/**
 * Fixed-slot decoder (fast-plate-ocr CCT models): each slot is an independent softmax over
 * [alphabet]; pad slots are dropped. [probs] is flattened [maxSlots * alphabet.length].
 */
fun decodeFixedSlot(probs: FloatArray, maxSlots: Int, alphabet: String, padChar: Char): OcrPrediction {
    val vocab = alphabet.length
    require(probs.size >= maxSlots * vocab) { "Expected ${maxSlots * vocab} probabilities, got ${probs.size}" }
    val sb = StringBuilder(maxSlots)
    val confs = FloatArray(maxSlots)
    var n = 0
    for (slot in 0 until maxSlots) {
        val offset = slot * vocab
        var bestIdx = 0
        var bestProb = probs[offset]
        for (c in 1 until vocab) {
            val p = probs[offset + c]
            if (p > bestProb) {
                bestProb = p
                bestIdx = c
            }
        }
        val ch = alphabet[bestIdx]
        if (ch != padChar) {
            sb.append(ch)
            confs[n++] = bestProb
        }
    }
    return OcrPrediction(sb.toString(), confs.copyOf(n))
}

/**
 * Greedy CTC decoder (PaddleOCR SVTR-style): index 0 of [dict] is the blank; repeated
 * adjacent tokens collapse. [probs] is flattened [timeSteps * dict.size].
 */
fun decodeCtcGreedy(probs: FloatArray, timeSteps: Int, dict: List<String>): OcrPrediction {
    val dictSize = dict.size
    require(probs.size >= timeSteps * dictSize) { "Expected ${timeSteps * dictSize} probabilities, got ${probs.size}" }
    val sb = StringBuilder()
    val confs = ArrayList<Float>()
    var prevIdx = 0
    for (t in 0 until timeSteps) {
        val offset = t * dictSize
        var bestIdx = 0
        var bestProb = probs[offset]
        for (c in 1 until dictSize) {
            val p = probs[offset + c]
            if (p > bestProb) {
                bestProb = p
                bestIdx = c
            }
        }
        if (bestIdx != 0 && bestIdx != prevIdx) {
            sb.append(dict[bestIdx])
            confs.add(bestProb)
        }
        prevIdx = bestIdx
    }
    return OcrPrediction(sb.toString(), confs.toFloatArray())
}
