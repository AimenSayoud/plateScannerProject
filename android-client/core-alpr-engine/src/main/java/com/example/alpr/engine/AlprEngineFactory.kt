package com.example.alpr.engine

import ai.onnxruntime.OrtEnvironment
import com.example.alpr.engine.consensus.RegionalSyntaxValidator
import com.example.alpr.engine.consensus.TemporalPlateTracker
import com.example.alpr.engine.detector.YoloPosePlateDetector
import com.example.alpr.engine.ocr.OnnxPlateOcrRecognizer
import com.example.alpr.engine.rectifier.PlatePerspectiveRectifier
import com.example.alpr.engine.runtime.ExecutionProvider
import com.example.alpr.engine.runtime.OrtSessionFactory
import org.json.JSONObject

/** A ready pipeline plus what it actually runs on, for display and diagnostics. */
class AlprEngine(
    val coordinator: AlprPipelineCoordinator,
    val detectorProvider: ExecutionProvider,
    val ocrProvider: ExecutionProvider,
    val regionCodes: List<String>
) : AutoCloseable by coordinator

/** Builds the full pipeline from model bytes, their manifest contracts and the syntax rules. */
object AlprEngineFactory {

    fun create(
        detectorModel: ByteArray,
        detectorContract: JSONObject,
        ocrModel: ByteArray,
        ocrContract: JSONObject,
        syntaxRulesJson: String,
        intraOpThreads: Int = 2,
        env: OrtEnvironment = OrtEnvironment.getEnvironment()
    ): AlprEngine {
        val sessions = OrtSessionFactory(env, intraOpThreads)
        val det = sessions.create(detectorModel)
        val ocr = sessions.create(ocrModel)
        val ocrSpec = OcrContract.fromJson(ocrContract)
        val validator = RegionalSyntaxValidator(syntaxRulesJson)

        val coordinator = AlprPipelineCoordinator(
            detector = YoloPosePlateDetector(env, det.session, DetectorContract.fromJson(detectorContract)),
            rectifier = PlatePerspectiveRectifier(ocrSpec.width, ocrSpec.height),
            ocr = OnnxPlateOcrRecognizer(env, ocr.session, ocrSpec),
            tracker = TemporalPlateTracker(),
            validator = validator
        )
        return AlprEngine(coordinator, det.provider, ocr.provider, validator.regions.keys.toList())
    }
}
