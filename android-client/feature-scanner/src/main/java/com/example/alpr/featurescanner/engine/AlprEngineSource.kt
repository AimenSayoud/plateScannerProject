package com.example.alpr.featurescanner.engine

import com.example.alpr.engine.AlprEngine

/** Supplies the loaded engine; bound in :app, where the model assets live. */
interface AlprEngineSource {
    /** Loads (once) and returns the engine. Throws if models are missing or fail verification. */
    suspend fun get(): AlprEngine

    /** Quality label of the shipped models ("smoke", "candidate", "production"). */
    suspend fun modelQuality(): Map<String, String>
}
