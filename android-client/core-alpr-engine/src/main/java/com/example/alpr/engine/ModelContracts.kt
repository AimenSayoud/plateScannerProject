package com.example.alpr.engine

import org.json.JSONObject

/**
 * Tensor contracts of the two models. They are read from the model manifest produced by
 * ml-platform/model_compiler/build_model_manifest.py, so Kotlin preprocessing can never
 * silently disagree with the model it is feeding.
 */
data class DetectorContract(
    val inputName: String,
    val inputSize: Int,
    val padValue: Int,
    val maxDetections: Int,
    val numKeypoints: Int
) {
    /** x1, y1, x2, y2, score, class, then (x, y, visibility) per keypoint. */
    val rowSize: Int get() = 6 + numKeypoints * 3

    companion object {
        fun fromJson(o: JSONObject) = DetectorContract(
            inputName = o.getString("input_name"),
            inputSize = o.getInt("input_size"),
            padValue = o.getInt("pad_value"),
            maxDetections = o.getInt("max_detections"),
            numKeypoints = o.getInt("num_keypoints")
        )
    }
}

enum class TensorLayout { NHWC, NCHW }

enum class TensorDType { UINT8, FLOAT32 }

enum class OcrDecoder { FIXED_SLOT, CTC }

data class OcrContract(
    val inputName: String,
    /** The plate-probability output; the model may also expose a region head. */
    val outputName: String,
    val layout: TensorLayout,
    val dtype: TensorDType,
    val height: Int,
    val width: Int,
    val channels: Int,
    val decoder: OcrDecoder,
    val maxSlots: Int,
    val alphabet: String,
    val padChar: Char,
    /** For FLOAT32 inputs: value = (pixel / 255 - mean) / std. Ignored for UINT8. */
    val mean: Float = 0f,
    val std: Float = 1f
) {
    companion object {
        fun fromJson(o: JSONObject) = OcrContract(
            inputName = o.getString("input_name"),
            outputName = o.getString("output_name"),
            layout = TensorLayout.valueOf(o.getString("layout")),
            dtype = TensorDType.valueOf(o.getString("dtype")),
            height = o.getInt("height"),
            width = o.getInt("width"),
            channels = o.getInt("channels"),
            decoder = OcrDecoder.valueOf(o.getString("decoder")),
            maxSlots = o.getInt("max_slots"),
            alphabet = o.getString("alphabet"),
            padChar = o.getString("pad_char")[0],
            mean = o.optDouble("mean", 0.0).toFloat(),
            std = o.optDouble("std", 1.0).toFloat()
        )
    }
}
