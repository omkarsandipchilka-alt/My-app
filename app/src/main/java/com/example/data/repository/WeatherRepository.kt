package com.example.data.repository

import android.util.Log
import com.example.data.local.WeatherCacheDao
import com.example.data.local.WeatherCacheEntity
import com.example.data.remote.OpenMeteoApi
import com.example.domain.WeatherSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private const val TAG = "WeatherRepository"

class WeatherRepository(
    private val api: OpenMeteoApi,
    private val cacheDao: WeatherCacheDao
) {
    val latestWeatherFlow: Flow<WeatherSnapshot?> = cacheDao.observeLatest().map { entity ->
        entity?.toDomain(isFromCache = true)
    }

    suspend fun refreshWeather(cityName: String, latitude: Double, longitude: Double): Result<WeatherSnapshot> {
        return try {
            val response = api.getCurrentWeather(latitude = latitude, longitude = longitude)
            val current = response.currentWeather
                ?: return Result.failure(IllegalStateException("Weather payload missing."))
            val entity = WeatherCacheEntity(
                id = 1,
                cityName = cityName,
                temperatureC = current.temperature,
                windSpeedKmh = current.windSpeed,
                weatherCode = current.weatherCode,
                conditionLabel = mapWmoCode(current.weatherCode),
                updatedAt = System.currentTimeMillis()
            )
            cacheDao.upsert(entity)
            Result.success(entity.toDomain(isFromCache = false))
        } catch (e: Exception) {
            Log.w(TAG, "Unable to refresh weather; falling back to cache", e)
            val cached = cacheDao.getLatest()?.toDomain(isFromCache = true)
            if (cached != null) {
                Result.success(cached)
            } else {
                Result.failure(e)
            }
        }
    }

    private fun mapWmoCode(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2 -> "Partly cloudy"
        3 -> "Overcast"
        45, 48 -> "Foggy"
        51, 53, 55, 56, 57 -> "Drizzle"
        61, 63, 65, 66, 67 -> "Rain"
        71, 73, 75, 77 -> "Snow"
        80, 81, 82 -> "Showers"
        85, 86 -> "Snow showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Fair"
    }
}
