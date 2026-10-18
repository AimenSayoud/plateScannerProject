package com.example.alpr.database.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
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
    val activeLearningEnabled: Boolean,
    val soundFeedbackEnabled: Boolean
)

/**
 * Reactive user preferences repository backed by Jetpack DataStore Preferences.
 */
class UserPreferencesRepository(private val dataStore: DataStore<Preferences>) {

    companion object {
        val KEY_SELECTED_REGION = stringPreferencesKey("key_selected_region")
        val KEY_PERFORMANCE_MODE = stringPreferencesKey("key_performance_mode")
        val KEY_ACTIVE_LEARNING = booleanPreferencesKey("key_active_learning_enabled")
        val KEY_SOUND_FEEDBACK = booleanPreferencesKey("key_sound_feedback_enabled")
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
            val region = preferences[KEY_SELECTED_REGION] ?: "FR"
            val perfModeStr = preferences[KEY_PERFORMANCE_MODE] ?: PerformanceMode.BALANCED.name
            val perfMode = try {
                PerformanceMode.valueOf(perfModeStr)
            } catch (e: Exception) {
                PerformanceMode.BALANCED
            }
            val activeLearning = preferences[KEY_ACTIVE_LEARNING] ?: true
            val soundFeedback = preferences[KEY_SOUND_FEEDBACK] ?: true

            UserPreferences(
                selectedRegion = region,
                performanceMode = perfMode,
                activeLearningEnabled = activeLearning,
                soundFeedbackEnabled = soundFeedback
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
}
