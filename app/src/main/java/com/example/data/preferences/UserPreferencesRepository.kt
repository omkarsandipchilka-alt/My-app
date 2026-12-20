package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.ThemeMode
import com.example.domain.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.akshuDataStore: DataStore<Preferences> by preferencesDataStore(name = "akshu_prefs")

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val TTS_ENABLED = booleanPreferencesKey("tts_enabled")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val OFFLINE_ONLY = booleanPreferencesKey("offline_only")
        val WEATHER_CITY = stringPreferencesKey("weather_city")
        val WEATHER_LAT = doublePreferencesKey("weather_lat")
        val WEATHER_LON = doublePreferencesKey("weather_lon")
    }

    val preferencesFlow: Flow<UserPreferences> = context.akshuDataStore.data.map { prefs ->
        val themeStr = prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name
        UserPreferences(
            themeMode = runCatching { ThemeMode.valueOf(themeStr) }.getOrDefault(ThemeMode.DARK),
            ttsEnabled = prefs[Keys.TTS_ENABLED] ?: true,
            speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.6f, 1.6f),
            offlineOnlyMode = prefs[Keys.OFFLINE_ONLY] ?: false,
            weatherCity = prefs[Keys.WEATHER_CITY] ?: "San Francisco",
            weatherLat = prefs[Keys.WEATHER_LAT] ?: 37.7749,
            weatherLon = prefs[Keys.WEATHER_LON] ?: -122.4194
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.akshuDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.akshuDataStore.edit { it[Keys.TTS_ENABLED] = enabled }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.akshuDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.6f, 1.6f) }
    }

    suspend fun setOfflineOnlyMode(enabled: Boolean) {
        context.akshuDataStore.edit { it[Keys.OFFLINE_ONLY] = enabled }
    }

    suspend fun setWeatherCity(name: String, lat: Double, lon: Double) {
        context.akshuDataStore.edit {
            it[Keys.WEATHER_CITY] = name
            it[Keys.WEATHER_LAT] = lat
            it[Keys.WEATHER_LON] = lon
        }
    }
}
