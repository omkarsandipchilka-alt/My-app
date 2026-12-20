package com.example.domain

enum class ThemeMode {
    DARK,
    LIGHT,
    SYSTEM
}

enum class MessageSender {
    USER,
    ASSISTANT
}

enum class MessageSource {
    LOCAL_ENGINE,
    GEMINI_CLOUD,
    OFFLINE_QUEUE,
    SYSTEM
}

enum class AssistantPhase {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR
}

enum class RoutineCategory {
    FOCUS,
    MORNING,
    NIGHT,
    MEDIA,
    DEVICE
}

data class AssistantMessage(
    val id: Long = 0L,
    val sender: MessageSender,
    val text: String,
    val source: MessageSource,
    val actionLabel: String? = null,
    val isPendingSync: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

data class RoutineItem(
    val id: Long = 0L,
    val title: String,
    val description: String,
    val triggerLabel: String,
    val commandText: String,
    val category: RoutineCategory,
    val isEnabled: Boolean = true,
    val runCount: Int = 0,
    val lastRunAt: Long? = null
)

data class CommandLogItem(
    val id: Long = 0L,
    val command: String,
    val result: String,
    val executionMode: String,
    val success: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

data class WeatherSnapshot(
    val cityName: String,
    val temperatureC: Double,
    val windSpeedKmh: Double,
    val weatherCode: Int,
    val conditionLabel: String,
    val isFromCache: Boolean,
    val updatedAt: Long
)

data class DeviceTelemetry(
    val batteryPercent: Int = 0,
    val isCharging: Boolean = false,
    val isOnline: Boolean = false,
    val networkType: String = "Offline",
    val isTorchOn: Boolean = false,
    val hasTorchHardware: Boolean = false,
    val mediaVolume: Int = 0,
    val mediaMaxVolume: Int = 15,
    val alarmVolume: Int = 0,
    val alarmMaxVolume: Int = 15,
    val ringVolume: Int = 0,
    val ringMaxVolume: Int = 15
)

sealed interface DeviceAction {
    data class SetFlashlight(val enabled: Boolean) : DeviceAction
    data object ToggleFlashlight : DeviceAction
    data class SetMediaVolume(val percent: Int) : DeviceAction
    data class AdjustVolume(val deltaPercent: Int) : DeviceAction
    data class OpenDialer(val phoneNumber: String?) : DeviceAction
    data class ComposeSms(val recipient: String?, val body: String) : DeviceAction
    data class SetTimer(val seconds: Int, val label: String) : DeviceAction
    data class SetAlarm(val hour: Int, val minute: Int, val label: String) : DeviceAction
    data class MediaControl(val command: MediaCommand) : DeviceAction
    data class OpenSettingsPanel(val panel: SettingsPanelTarget) : DeviceAction
    data object CheckWeather : DeviceAction
    data object CheckBattery : DeviceAction
}

enum class MediaCommand {
    PLAY_PAUSE,
    NEXT,
    PREVIOUS
}

enum class SettingsPanelTarget(val label: String) {
    WIFI("Wi-Fi"),
    INTERNET("Internet"),
    BLUETOOTH("Bluetooth"),
    VOLUME("Volume"),
    DISPLAY("Display"),
    BATTERY_SAVER("Battery Saver"),
    APP_DETAILS("App Permissions")
}

data class ParsedCommand(
    val action: DeviceAction,
    val confirmationMessage: String,
    val actionBadge: String
)

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val ttsEnabled: Boolean = true,
    val speechRate: Float = 1.0f,
    val offlineOnlyMode: Boolean = false,
    val weatherCity: String = "San Francisco",
    val weatherLat: Double = 37.7749,
    val weatherLon: Double = -122.4194
)

data class ActionResult(
    val success: Boolean,
    val message: String,
    val badge: String
)
