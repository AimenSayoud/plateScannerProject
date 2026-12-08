package com.example.alpr.di

import com.example.alpr.engine.AlprEngine
import com.example.alpr.engine.AlprEngineFactory
import com.example.alpr.featurescanner.engine.AlprEngineSource
import com.example.alpr.modelmanager.ModelAssetManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

/** Builds the engine once from checksum-verified model assets. */
@Singleton
class AssetAlprEngineSource @Inject constructor(
    private val models: ModelAssetManager,
    @Named("syntaxRules") private val syntaxRules: String
) : AlprEngineSource {

    private val mutex = Mutex()
    private var engine: AlprEngine? = null
    private var quality: Map<String, String> = emptyMap()

    override suspend fun get(): AlprEngine = mutex.withLock {
        engine ?: run {
            val detector = models.load(ModelAssetManager.DETECTOR)
            val ocr = models.load(ModelAssetManager.OCR)
            quality = mapOf(detector.role to detector.quality, ocr.role to ocr.quality)
            AlprEngineFactory.create(detector.bytes, detector.contract, ocr.bytes, ocr.contract, syntaxRules).also { engine = it }
        }
    }

    override suspend fun modelQuality(): Map<String, String> = mutex.withLock { quality }
}
