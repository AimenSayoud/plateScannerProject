package com.example.alpr.di

import ai.onnxruntime.OrtEnvironment
import android.content.Context
import com.example.alpr.database.AlprDatabase
import com.example.alpr.database.dao.ScanHistoryDao
import com.example.alpr.database.preferences.UserPreferencesRepository
import com.example.alpr.database.preferences.dataStore
import com.example.alpr.engine.consensus.RegionalSyntaxValidator
import com.example.alpr.engine.consensus.TemporalPlateTracker
import com.example.alpr.engine.rectifier.PlatePerspectiveRectifier
import com.example.alpr.modelmanager.ModelAssetManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.InputStreamReader
import javax.inject.Singleton

/**
 * Main Dagger Hilt dependency injection module.
 * Provides singleton lifecycle instances across all feature modules.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAlprDatabase(@ApplicationContext context: Context): AlprDatabase {
        return AlprDatabase.getInstance(context)
    }

    @Provides
    @Singleton
    fun provideScanHistoryDao(database: AlprDatabase): ScanHistoryDao {
        return database.scanHistoryDao()
    }

    @Provides
    @Singleton
    fun provideUserPreferencesRepository(@ApplicationContext context: Context): UserPreferencesRepository {
        return UserPreferencesRepository(context.dataStore)
    }

    @Provides
    @Singleton
    fun provideModelAssetManager(@ApplicationContext context: Context): ModelAssetManager {
        return ModelAssetManager(context = context)
    }

    @Provides
    @Singleton
    fun provideOrtEnvironment(): OrtEnvironment {
        return OrtEnvironment.getEnvironment()
    }

    @Provides
    @Singleton
    fun providePlatePerspectiveRectifier(): PlatePerspectiveRectifier {
        return PlatePerspectiveRectifier()
    }

    @Provides
    @Singleton
    fun provideTemporalPlateTracker(): TemporalPlateTracker {
        return TemporalPlateTracker(windowSize = 5, minConsensusFrames = 3, minConfidenceThreshold = 0.78f)
    }

    @Provides
    @Singleton
    fun provideRegionalSyntaxValidator(@ApplicationContext context: Context): RegionalSyntaxValidator {
        val jsonString = context.assets.open("regional_syntax_rules.json").use { stream ->
            InputStreamReader(stream, Charsets.UTF_8).readText()
        }
        return RegionalSyntaxValidator(jsonString)
    }
}
