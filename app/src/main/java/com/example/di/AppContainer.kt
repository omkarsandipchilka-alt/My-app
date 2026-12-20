package com.example.di

import android.content.Context
import com.example.BuildConfig
import com.example.data.local.AkshuDatabase
import com.example.data.preferences.UserPreferencesRepository
import com.example.data.remote.OpenMeteoApi
import com.example.data.repository.AiRepository
import com.example.data.repository.AssistantRepository
import com.example.data.repository.DeviceControlRepository
import com.example.data.repository.WeatherRepository
import com.example.platform.RoutineScheduler

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: AkshuDatabase = AkshuDatabase.getInstance(appContext)
    val openMeteoApi: OpenMeteoApi = OpenMeteoApi.create(isDebug = BuildConfig.DEBUG)

    val preferencesRepository: UserPreferencesRepository = UserPreferencesRepository(appContext)
    val assistantRepository: AssistantRepository = AssistantRepository(
        messageDao = database.messageDao(),
        routineDao = database.routineDao(),
        commandLogDao = database.commandLogDao()
    )
    val deviceControlRepository: DeviceControlRepository = DeviceControlRepository(appContext)
    val weatherRepository: WeatherRepository = WeatherRepository(
        api = openMeteoApi,
        cacheDao = database.weatherCacheDao()
    )
    val aiRepository: AiRepository = AiRepository()
    val routineScheduler: RoutineScheduler = RoutineScheduler(appContext)
}
