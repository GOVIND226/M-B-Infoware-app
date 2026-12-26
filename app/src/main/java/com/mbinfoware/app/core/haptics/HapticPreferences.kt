package com.mbinfoware.app.core.haptics

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.hapticDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mb_haptic_preferences"
)

/**
 * Jetpack DataStore-backed local haptic preferences.
 * Never retains an Activity Context and never syncs device-level haptics to Firestore.
 */
class HapticPreferences(
    private val dataStore: DataStore<Preferences>
) {
    val settingsFlow: Flow<HapticSettings> = dataStore.data
        .catch { err ->
            if (err is IOException) {
                emit(emptyPreferences())
            } else {
                throw err
            }
        }
        .map { prefs ->
            HapticSettings(
                enabled = prefs[KEY_ENABLED] ?: true,
                intensity = HapticIntensity.fromWire(prefs[KEY_INTENSITY])
            )
        }

    suspend fun setEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ENABLED] = enabled
        }
    }

    suspend fun setIntensity(intensity: HapticIntensity) {
        dataStore.edit { prefs ->
            prefs[KEY_INTENSITY] = intensity.name
        }
    }

    companion object {
        val KEY_ENABLED = booleanPreferencesKey("haptics_enabled")
        val KEY_INTENSITY = stringPreferencesKey("haptic_intensity")

        @Volatile
        private var instance: HapticPreferences? = null

        fun getInstance(context: Context): HapticPreferences {
            return instance ?: synchronized(this) {
                instance ?: HapticPreferences(context.applicationContext.hapticDataStore).also {
                    instance = it
                }
            }
        }
    }
}

