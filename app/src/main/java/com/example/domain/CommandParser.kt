package com.example.domain

import java.util.Locale

/**
 * Deterministic, zero-latency on-device command parser.
 * Allows Akshu to execute device controls completely offline before calling Gemini.
 */
object CommandParser {

    private val timerRegex = Regex(
        """(\d+)\s*(second|seconds|sec|secs|minute|minutes|min|mins|hour|hours|hr|hrs)""",
        RegexOption.IGNORE_CASE
    )
    private val alarmRegex = Regex(
        """(\d{1,2})(?::(\d{2}))?\s*(am|pm)?""",
        RegexOption.IGNORE_CASE
    )
    private val volumePercentRegex = Regex("""(\d{1,3})\s*%?""")
    private val phoneRegex = Regex("""[+]?[\d\s\-()]{3,20}""")
    private val smsBodyRegex = Regex(
        """(?:text|sms|message)\s+(.+?)\s+(?:saying|that|:)\s+(.+)""",
        RegexOption.IGNORE_CASE
    )
    private val smsSimpleRegex = Regex(
        """(?:text|sms|message)\s+(.+)""",
        RegexOption.IGNORE_CASE
    )
    private val callRegex = Regex(
        """(?:call|dial|phone)\s+(.+)""",
        RegexOption.IGNORE_CASE
    )

    fun parse(rawInput: String): ParsedCommand? {
        val text = rawInput.trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase(Locale.ROOT)

        // Flashlight / Torch
        if (lower.contains("flashlight") || lower.contains("torch") || lower.contains("light")) {
            return when {
                lower.contains("off") || lower.contains("disable") || lower.contains("stop") ->
                    ParsedCommand(DeviceAction.SetFlashlight(false), "Turning flashlight off.", "TORCH · OFF")
                lower.contains("on") || lower.contains("enable") || lower.contains("start") ->
                    ParsedCommand(DeviceAction.SetFlashlight(true), "Turning flashlight on.", "TORCH · ON")
                lower.contains("toggle") || lower == "flashlight" || lower == "torch" ->
                    ParsedCommand(DeviceAction.ToggleFlashlight, "Toggling flashlight.", "TORCH")
                else -> null
            }
        }

        // Media Playback
        if (lower.contains("next song") || lower.contains("next track") || lower.contains("skip song") || lower == "skip" || lower == "next") {
            return ParsedCommand(DeviceAction.MediaControl(MediaCommand.NEXT), "Skipping to next track.", "MEDIA · NEXT")
        }
        if (lower.contains("previous song") || lower.contains("previous track") || lower.contains("last song") || lower == "previous") {
            return ParsedCommand(DeviceAction.MediaControl(MediaCommand.PREVIOUS), "Returning to previous track.", "MEDIA · PREV")
        }
        if (lower.contains("pause music") || lower.contains("play music") || lower.contains("resume music") ||
            lower.contains("pause media") || lower.contains("play/pause") || lower == "pause" || lower == "resume"
        ) {
            return ParsedCommand(DeviceAction.MediaControl(MediaCommand.PLAY_PAUSE), "Toggling media playback.", "MEDIA")
        }

        // Volume Control
        if (lower.contains("volume") || lower.contains("mute") || lower.contains("unmute")) {
            when {
                lower.contains("mute") && !lower.contains("unmute") ->
                    return ParsedCommand(DeviceAction.SetMediaVolume(0), "Muting media volume.", "VOL · 0%")
                lower.contains("max") || lower.contains("full") ->
                    return ParsedCommand(DeviceAction.SetMediaVolume(100), "Setting media volume to 100%.", "VOL · 100%")
                lower.contains("up") || lower.contains("louder") || lower.contains("increase") ->
                    return ParsedCommand(DeviceAction.AdjustVolume(15), "Raising media volume.", "VOL +15%")
                lower.contains("down") || lower.contains("quieter") || lower.contains("decrease") || lower.contains("lower") ->
                    return ParsedCommand(DeviceAction.AdjustVolume(-15), "Lowering media volume.", "VOL -15%")
                else -> {
                    val percentMatch = volumePercentRegex.find(lower)
                    if (percentMatch != null) {
                        val value = percentMatch.groupValues[1].toIntOrNull()?.coerceIn(0, 100)
                        if (value != null) {
                            return ParsedCommand(
                                DeviceAction.SetMediaVolume(value),
                                "Setting media volume to $value%.",
                                "VOL · $value%"
                            )
                        }
                    }
                }
            }
        }

        // Timer
        if (lower.contains("timer")) {
            val match = timerRegex.find(lower)
            if (match != null) {
                val amount = match.groupValues[1].toIntOrNull() ?: 1
                val unit = match.groupValues[2].lowercase(Locale.ROOT)
                val seconds = when {
                    unit.startsWith("h") -> amount * 3600
                    unit.startsWith("m") -> amount * 60
                    else -> amount
                }
                return ParsedCommand(
                    DeviceAction.SetTimer(seconds.coerceAtLeast(1), "Akshu Timer"),
                    "Setting a timer for $amount $unit.",
                    "TIMER"
                )
            }
        }

        // Alarm
        if (lower.contains("alarm") || lower.startsWith("wake me")) {
            val cleaned = lower.replace("set an alarm", "")
                .replace("set alarm", "")
                .replace("alarm", "")
                .replace("wake me", "")
                .replace("at", "")
                .replace("for", "")
                .trim()
            val match = alarmRegex.find(cleaned)
            if (match != null) {
                var hour = match.groupValues[1].toIntOrNull() ?: 7
                val minute = match.groupValues[2].toIntOrNull() ?: 0
                val meridiem = match.groupValues[3].lowercase(Locale.ROOT)
                if (meridiem == "pm" && hour in 1..11) hour += 12
                if (meridiem == "am" && hour == 12) hour = 0
                if (hour in 0..23 && minute in 0..59) {
                    val formatted = String.format(Locale.ROOT, "%02d:%02d", hour, minute)
                    return ParsedCommand(
                        DeviceAction.SetAlarm(hour, minute, "Akshu Alarm"),
                        "Opening alarm clock for $formatted.",
                        "ALARM · $formatted"
                    )
                }
            }
        }

        // SMS Composer (Play-compliant ACTION_SENDTO)
        if (lower.startsWith("text ") || lower.startsWith("sms ") || lower.startsWith("send sms") || lower.startsWith("message ")) {
            val normalized = text.replace(Regex("""^send\s+""", RegexOption.IGNORE_CASE), "")
            val bodyMatch = smsBodyRegex.find(normalized)
            if (bodyMatch != null) {
                val recipient = bodyMatch.groupValues[1].trim()
                val body = bodyMatch.groupValues[2].trim()
                return ParsedCommand(
                    DeviceAction.ComposeSms(recipient.takeIf { it.any(Char::isDigit) }, body),
                    "Preparing SMS to $recipient.",
                    "SMS"
                )
            }
            val simpleMatch = smsSimpleRegex.find(normalized)
            if (simpleMatch != null) {
                val rest = simpleMatch.groupValues[1].trim()
                val number = if (rest.any(Char::isDigit)) rest else null
                return ParsedCommand(
                    DeviceAction.ComposeSms(number, if (number == null) rest else ""),
                    "Opening SMS composer.",
                    "SMS"
                )
            }
        }

        // Dialer (Play-compliant ACTION_DIAL)
        if (lower.startsWith("call ") || lower.startsWith("dial ") || lower.startsWith("phone ")) {
            val target = callRegex.find(text)?.groupValues?.get(1)?.trim()
            val numberCandidate = target?.takeIf { phoneRegex.matches(it) }?.replace(Regex("""[^\d+]"""), "")
            return ParsedCommand(
                DeviceAction.OpenDialer(numberCandidate),
                if (numberCandidate != null) "Opening dialer with $numberCandidate." else "Opening phone dialer.",
                "DIALER"
            )
        }

        // System Settings Panels
        if (lower.contains("wi-fi") || lower.contains("wifi")) {
            return ParsedCommand(DeviceAction.OpenSettingsPanel(SettingsPanelTarget.WIFI), "Opening Wi-Fi settings panel.", "SETTINGS")
        }
        if (lower.contains("bluetooth")) {
            return ParsedCommand(DeviceAction.OpenSettingsPanel(SettingsPanelTarget.BLUETOOTH), "Opening Bluetooth settings.", "SETTINGS")
        }
        if (lower.contains("internet") || lower.contains("network settings")) {
            return ParsedCommand(DeviceAction.OpenSettingsPanel(SettingsPanelTarget.INTERNET), "Opening internet settings panel.", "SETTINGS")
        }
        if (lower.contains("display") || lower.contains("brightness")) {
            return ParsedCommand(DeviceAction.OpenSettingsPanel(SettingsPanelTarget.DISPLAY), "Opening display settings.", "SETTINGS")
        }
        if (lower.contains("battery saver")) {
            return ParsedCommand(DeviceAction.OpenSettingsPanel(SettingsPanelTarget.BATTERY_SAVER), "Opening battery saver settings.", "SETTINGS")
        }
        if (lower.contains("sound settings") || lower.contains("volume panel")) {
            return ParsedCommand(DeviceAction.OpenSettingsPanel(SettingsPanelTarget.VOLUME), "Opening volume panel.", "SETTINGS")
        }

        // Telemetry checks
        if (lower.contains("battery")) {
            return ParsedCommand(DeviceAction.CheckBattery, "Checking live battery level.", "TELEMETRY")
        }
        if (lower.contains("weather") || lower.contains("forecast") || lower.contains("temperature")) {
            return ParsedCommand(DeviceAction.CheckWeather, "Checking local weather forecast.", "WEATHER")
        }

        return null
    }
}
