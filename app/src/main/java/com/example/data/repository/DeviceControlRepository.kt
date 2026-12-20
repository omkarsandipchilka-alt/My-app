package com.example.data.repository

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import com.example.domain.ActionResult
import com.example.domain.DeviceAction
import com.example.domain.DeviceTelemetry
import com.example.domain.MediaCommand
import com.example.domain.SettingsPanelTarget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "DeviceControlRepo"

/**
 * Play-policy-compliant device automation engine.
 * Uses zero dangerous permissions for calls (ACTION_DIAL), SMS (ACTION_SENDTO),
 * alarms/timers (AlarmClock), media keys (AudioManager), settings panels, and torch control.
 */
class DeviceControlRepository(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val torchCameraId: String? by lazy {
        runCatching {
            cameraManager?.cameraIdList?.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                hasFlash && facing == CameraCharacteristics.LENS_FACING_BACK
            }
        }.getOrNull()
    }

    private val _isTorchOn = MutableStateFlow(false)
    val isTorchOn: StateFlow<Boolean> = _isTorchOn.asStateFlow()

    fun isOnline(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun readTelemetry(): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt() else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val network = connectivityManager.activeNetwork
        val caps = network?.let { connectivityManager.getNetworkCapabilities(it) }
        val connected = caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val networkType = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            connected -> "Connected"
            else -> "Offline"
        }

        return DeviceTelemetry(
            batteryPercent = batteryPct,
            isCharging = isCharging,
            isOnline = connected,
            networkType = networkType,
            isTorchOn = _isTorchOn.value,
            hasTorchHardware = torchCameraId != null,
            mediaVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC),
            mediaMaxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1),
            alarmVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM),
            alarmMaxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM).coerceAtLeast(1),
            ringVolume = audioManager.getStreamVolume(AudioManager.STREAM_RING),
            ringMaxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_RING).coerceAtLeast(1)
        )
    }

    fun execute(action: DeviceAction): ActionResult {
        return when (action) {
            is DeviceAction.SetFlashlight -> setTorch(action.enabled)
            DeviceAction.ToggleFlashlight -> setTorch(!_isTorchOn.value)
            is DeviceAction.SetMediaVolume -> setStreamPercent(AudioManager.STREAM_MUSIC, action.percent, "Media volume")
            is DeviceAction.AdjustVolume -> {
                val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                val targetPct = ((current * 100f) / max).toInt() + action.deltaPercent
                setStreamPercent(AudioManager.STREAM_MUSIC, targetPct.coerceIn(0, 100), "Media volume")
            }
            is DeviceAction.OpenDialer -> openDialer(action.phoneNumber)
            is DeviceAction.ComposeSms -> composeSms(action.recipient, action.body)
            is DeviceAction.SetTimer -> setTimer(action.seconds, action.label)
            is DeviceAction.SetAlarm -> setAlarm(action.hour, action.minute, action.label)
            is DeviceAction.MediaControl -> dispatchMediaKey(action.command)
            is DeviceAction.OpenSettingsPanel -> openSettings(action.panel)
            DeviceAction.CheckBattery -> {
                val t = readTelemetry()
                val chargingText = if (t.isCharging) "and charging" else "on battery"
                ActionResult(true, "Battery is at ${t.batteryPercent}% $chargingText (${t.networkType}).", "BATTERY · ${t.batteryPercent}%")
            }
            DeviceAction.CheckWeather -> ActionResult(true, "Refreshing weather forecast.", "WEATHER")
        }
    }

    fun setStreamVolume(streamType: Int, volume: Int, label: String): ActionResult {
        return try {
            val max = audioManager.getStreamMaxVolume(streamType).coerceAtLeast(1)
            val safeVol = volume.coerceIn(0, max)
            audioManager.setStreamVolume(streamType, safeVol, 0)
            val pct = ((safeVol * 100f) / max).toInt()
            ActionResult(true, "$label set to $pct%.", "VOL · $pct%")
        } catch (e: SecurityException) {
            Log.w(TAG, "Volume adjustment blocked by Do Not Disturb", e)
            ActionResult(false, "$label change requires Do Not Disturb access.", "DND BLOCK")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to change volume", e)
            ActionResult(false, "Could not adjust $label.", "ERROR")
        }
    }

    private fun setStreamPercent(streamType: Int, percent: Int, label: String): ActionResult {
        val max = audioManager.getStreamMaxVolume(streamType).coerceAtLeast(1)
        val target = ((percent.coerceIn(0, 100) / 100f) * max).toInt()
        return setStreamVolume(streamType, target, label)
    }

    private fun setTorch(enabled: Boolean): ActionResult {
        val id = torchCameraId
        if (id == null || cameraManager == null) {
            _isTorchOn.value = false
            return ActionResult(false, "No camera flashlight detected on this device.", "NO TORCH")
        }
        return try {
            cameraManager.setTorchMode(id, enabled)
            _isTorchOn.value = enabled
            ActionResult(true, if (enabled) "Flashlight turned on." else "Flashlight turned off.", if (enabled) "TORCH · ON" else "TORCH · OFF")
        } catch (e: Exception) {
            Log.e(TAG, "Flashlight toggle failed", e)
            ActionResult(false, "Unable to control flashlight right now.", "TORCH ERR")
        }
    }

    private fun openDialer(phoneNumber: String?): ActionResult {
        val uri = if (!phoneNumber.isNullOrBlank()) Uri.parse("tel:$phoneNumber") else Uri.parse("tel:")
        val intent = Intent(Intent.ACTION_DIAL, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(intent, "Phone dialer opened.", "DIALER", "No dialer app available.")
    }

    private fun composeSms(recipient: String?, body: String): ActionResult {
        val target = recipient?.replace(Regex("""[^\d+]"""), "").orEmpty()
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$target")).apply {
            if (body.isNotBlank()) putExtra("sms_body", body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(intent, "SMS composer opened.", "SMS", "No messaging app available.")
    }

    private fun setTimer(seconds: Int, label: String): ActionResult {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds.coerceAtLeast(1))
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(intent, "Timer set for ${formatDuration(seconds)}.", "TIMER", "No clock app available to set timer.")
    }

    private fun setAlarm(hour: Int, minute: Int, label: String): ActionResult {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour.coerceIn(0, 23))
            putExtra(AlarmClock.EXTRA_MINUTES, minute.coerceIn(0, 59))
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val formatted = String.format("%02d:%02d", hour, minute)
        return launchIntent(intent, "Alarm prepared for $formatted.", "ALARM", "No clock app available to set alarm.")
    }

    private fun dispatchMediaKey(command: MediaCommand): ActionResult {
        val keyCode = when (command) {
            MediaCommand.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            MediaCommand.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
            MediaCommand.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val now = SystemClock.uptimeMillis()
        return try {
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
            val label = when (command) {
                MediaCommand.PLAY_PAUSE -> "Play/Pause sent."
                MediaCommand.NEXT -> "Next track sent."
                MediaCommand.PREVIOUS -> "Previous track sent."
            }
            ActionResult(true, label, "MEDIA")
        } catch (e: Exception) {
            Log.e(TAG, "Media key dispatch failed", e)
            ActionResult(false, "No active media player responded.", "MEDIA ERR")
        }
    }

    private fun openSettings(panel: SettingsPanelTarget): ActionResult {
        val intent = when (panel) {
            SettingsPanelTarget.WIFI -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_WIFI)
                else Intent(Settings.ACTION_WIFI_SETTINGS)
            }
            SettingsPanelTarget.INTERNET -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                else Intent(Settings.ACTION_WIRELESS_SETTINGS)
            }
            SettingsPanelTarget.VOLUME -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_VOLUME)
                else Intent(Settings.ACTION_SOUND_SETTINGS)
            }
            SettingsPanelTarget.BLUETOOTH -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            SettingsPanelTarget.DISPLAY -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            SettingsPanelTarget.BATTERY_SAVER -> Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            SettingsPanelTarget.APP_DETAILS -> Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIntent(intent, "${panel.label} panel opened.", "SETTINGS", "Could not open ${panel.label} settings.")
    }

    private fun launchIntent(
        intent: Intent,
        successMsg: String,
        badge: String,
        fallbackError: String
    ): ActionResult {
        return try {
            context.startActivity(intent)
            ActionResult(true, successMsg, badge)
        } catch (e: Exception) {
            Log.w(TAG, "Intent launch failed: ${intent.action}", e)
            ActionResult(false, fallbackError, "UNAVAILABLE")
        }
    }

    private fun formatDuration(totalSeconds: Int): String {
        val h = totalSeconds / 3600
        val m = (totalSeconds % 3600) / 60
        val s = totalSeconds % 60
        return buildString {
            if (h > 0) append("${h}h ")
            if (m > 0) append("${m}m ")
            if (s > 0 || (h == 0 && m == 0)) append("${s}s")
        }.trim()
    }
}
