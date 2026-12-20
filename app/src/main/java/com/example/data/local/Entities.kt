package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.AssistantMessage
import com.example.domain.CommandLogItem
import com.example.domain.MessageSender
import com.example.domain.MessageSource
import com.example.domain.RoutineCategory
import com.example.domain.RoutineItem
import com.example.domain.WeatherSnapshot

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sender: String,
    val text: String,
    val source: String,
    val actionLabel: String? = null,
    val isPendingSync: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun toDomain(): AssistantMessage = AssistantMessage(
        id = id,
        sender = runCatching { MessageSender.valueOf(sender) }.getOrDefault(MessageSender.ASSISTANT),
        text = text,
        source = runCatching { MessageSource.valueOf(source) }.getOrDefault(MessageSource.LOCAL_ENGINE),
        actionLabel = actionLabel,
        isPendingSync = isPendingSync,
        timestamp = timestamp
    )
}

@Entity(tableName = "routines")
data class RoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val description: String,
    val triggerLabel: String,
    val commandText: String,
    val category: String,
    val isEnabled: Boolean = true,
    val runCount: Int = 0,
    val lastRunAt: Long? = null
) {
    fun toDomain(): RoutineItem = RoutineItem(
        id = id,
        title = title,
        description = description,
        triggerLabel = triggerLabel,
        commandText = commandText,
        category = runCatching { RoutineCategory.valueOf(category) }.getOrDefault(RoutineCategory.DEVICE),
        isEnabled = isEnabled,
        runCount = runCount,
        lastRunAt = lastRunAt
    )
}

@Entity(tableName = "command_logs")
data class CommandLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val command: String,
    val result: String,
    val executionMode: String,
    val success: Boolean,
    val timestamp: Long = System.currentTimeMillis()
) {
    fun toDomain(): CommandLogItem = CommandLogItem(
        id = id,
        command = command,
        result = result,
        executionMode = executionMode,
        success = success,
        timestamp = timestamp
    )
}

@Entity(tableName = "weather_cache")
data class WeatherCacheEntity(
    @PrimaryKey val id: Int = 1,
    val cityName: String,
    val temperatureC: Double,
    val windSpeedKmh: Double,
    val weatherCode: Int,
    val conditionLabel: String,
    val updatedAt: Long
) {
    fun toDomain(isFromCache: Boolean): WeatherSnapshot = WeatherSnapshot(
        cityName = cityName,
        temperatureC = temperatureC,
        windSpeedKmh = windSpeedKmh,
        weatherCode = weatherCode,
        conditionLabel = conditionLabel,
        isFromCache = isFromCache,
        updatedAt = updatedAt
    )
}
