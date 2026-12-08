package com.example.alpr.di

import android.content.Context
import com.example.alpr.database.AlprDatabase
import com.example.alpr.database.dao.ScanHistoryDao
import com.example.alpr.database.preferences.UserPreferencesRepository
import com.example.alpr.database.preferences.dataStore
import com.example.alpr.database.storage.ActiveLearningCollector
import com.example.alpr.database.storage.LabelledSampleStore
import com.example.alpr.database.storage.PlateCropStore
import com.example.alpr.database.storage.ScanRetention
import com.example.alpr.engine.consensus.RegionalSyntaxValidator
import com.example.alpr.featurescanner.engine.AlprEngineSource
import com.example.alpr.featuresettings.SupportedRegions
import com.example.alpr.modelmanager.ModelAssetManager
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    const val SYNTAX_RULES_ASSET = "regional_syntax_rules.json"

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AlprDatabase = AlprDatabase.build(context)

    @Provides
    fun provideScanHistoryDao(database: AlprDatabase): ScanHistoryDao = database.scanHistoryDao()

    @Provides
    @Singleton
    fun providePreferences(@ApplicationContext context: Context) = UserPreferencesRepository(context.dataStore)

    /** App-private, excluded from backup (see res/xml/backup_rules.xml). */
    @Provides
    @Singleton
    fun provideCropStore(@ApplicationContext context: Context) = PlateCropStore(File(context.noBackupFilesDir, "crops"))

    @Provides
    @Singleton
    fun provideHardCaseCollector(@ApplicationContext context: Context) =
        ActiveLearningCollector(File(context.noBackupFilesDir, "hard_cases"))

    @Provides
    @Singleton
    fun provideLabelledSamples(@ApplicationContext context: Context) =
        LabelledSampleStore(File(context.noBackupFilesDir, "samples"))

    @Provides
    @Singleton
    fun provideRetention(dao: ScanHistoryDao, crops: PlateCropStore) = ScanRetention(dao, crops)

    @Provides
    @Singleton
    fun provideModelAssetManager(@ApplicationContext context: Context) =
        ModelAssetManager { name -> context.assets.open(name).use { it.readBytes() } }

    @Provides
    @Singleton
    @Named("syntaxRules")
    fun provideSyntaxRules(@ApplicationContext context: Context): String =
        context.assets.open(SYNTAX_RULES_ASSET).use { it.readBytes().toString(Charsets.UTF_8) }

    @Provides
    @Singleton
    fun provideSupportedRegions(@Named("syntaxRules") rules: String): SupportedRegions {
        // Algeria-only build: the shipped OCR reads digits only (docs/ALGERIA_PLAN.md)
        check("DZ" in RegionalSyntaxValidator(rules).regions) { "Syntax rules lack the DZ region" }
        return SupportedRegions(listOf("DZ"))
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class EngineModule {
    @Binds
    abstract fun bindEngineSource(impl: AssetAlprEngineSource): AlprEngineSource
}
