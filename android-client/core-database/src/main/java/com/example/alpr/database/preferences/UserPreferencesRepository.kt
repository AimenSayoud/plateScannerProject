package com.example.alpr.database.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "alpr_user_preferences")

enum class PerformanceMode {
    HIGH_ACCURACY,
    BALANCED,
    BATTERY_SAVER
}

data class UserPreferences(
    val selectedRegion: String,
    val performanceMode: PerformanceMode,
    /** Off by default: collecting plate images needs the user's explicit opt-in. */
    val activeLearningEnabled: Boolean,
    val soundFeedbackEnabled: Boolean,
    /** Scan records and crops older than this are deleted; 0 keeps them forever. */
    val retentionDays: Int,
    /** Off by default: shows live FPS and ms inference latency in the camera pill when enabled. */
    val showDebugTelemetry: Boolean = false
) {
    companion object {
        const val DEFAULT_RETENTION_DAYS = 30
    }
}

/**
 * Reactive user preferences repository backed by Jetpack DataStore Preferences.
 */
class UserPreferencesRepository(private val dataStore: DataStore<Preferences>) {

    companion object {
        val KEY_SELECTED_REGION = stringPreferencesKey("key_selected_region")
        val KEY_PERFORMANCE_MODE = stringPreferencesKey("key_performance_mode")
        val KEY_ACTIVE_LEARNING = booleanPreferencesKey("key_active_learning_enabled")
        val KEY_SOUND_FEEDBACK = booleanPreferencesKey("key_sound_feedback_enabled")
        val KEY_RETENTION_DAYS = intPreferencesKey("key_retention_days")
        val KEY_SHOW_DEBUG_TELEMETRY = booleanPreferencesKey("key_show_debug_telemetry")

        /** The app ships the Algerian OCR model; other regions need their own model pack. */
        const val DEFAULT_REGION = "DZ"
    }

    val userPreferencesFlow: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val region = preferences[KEY_SELECTED_REGION] ?: DEFAULT_REGION
            val perfModeStr = preferences[KEY_PERFORMANCE_MODE] ?: PerformanceMode.BALANCED.name
            val perfMode = try {
                PerformanceMode.valueOf(perfModeStr)
            } catch (_: Exception) {
                PerformanceMode.BALANCED
            }
            val activeLearning = preferences[KEY_ACTIVE_LEARNING] ?: false
            val soundFeedback = preferences[KEY_SOUND_FEEDBACK] ?: true

            UserPreferences(
                selectedRegion = region,
                performanceMode = perfMode,
                activeLearningEnabled = activeLearning,
                soundFeedbackEnabled = soundFeedback,
                retentionDays = preferences[KEY_RETENTION_DAYS] ?: UserPreferences.DEFAULT_RETENTION_DAYS,
                showDebugTelemetry = preferences[KEY_SHOW_DEBUG_TELEMETRY] ?: false
            )
        }

    suspend fun setSelectedRegion(regionCode: String) {
        dataStore.edit { preferences ->
            preferences[KEY_SELECTED_REGION] = regionCode.uppercase()
        }
    }

    suspend fun setPerformanceMode(mode: PerformanceMode) {
        dataStore.edit { preferences ->
            preferences[KEY_PERFORMANCE_MODE] = mode.name
        }
    }

    suspend fun setActiveLearningEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_ACTIVE_LEARNING] = enabled
        }
    }

    suspend fun setSoundFeedbackEnabled(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_SOUND_FEEDBACK] = enabled
        }
    }

    suspend fun setRetentionDays(days: Int) {
        require(days >= 0) { "Retention must be >= 0 days" }
        dataStore.edit { preferences ->
            preferences[KEY_RETENTION_DAYS] = days
        }
    }

    suspend fun setShowDebugTelemetry(enabled: Boolean) {
        dataStore.edit { preferences ->
            preferences[KEY_SHOW_DEBUG_TELEMETRY] = enabled
        }
    }
}
