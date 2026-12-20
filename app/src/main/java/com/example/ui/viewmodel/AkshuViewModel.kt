package com.example.ui.viewmodel

import android.app.Application
import android.media.AudioManager
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.di.AppContainer
import com.example.domain.ActionResult
import com.example.domain.AssistantMessage
import com.example.domain.AssistantPhase
import com.example.domain.CommandLogItem
import com.example.domain.CommandParser
import com.example.domain.DeviceAction
import com.example.domain.DeviceTelemetry
import com.example.domain.MessageSender
import com.example.domain.MessageSource
import com.example.domain.RoutineCategory
import com.example.domain.RoutineItem
import com.example.domain.ThemeMode
import com.example.domain.UserPreferences
import com.example.domain.WeatherSnapshot
import com.example.platform.AkshuAssistantService
import com.example.platform.VoiceAssistantController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "AkshuViewModel"

data class AkshuUiState(
    val phase: AssistantPhase = AssistantPhase.IDLE,
    val streamingText: String = "",
    val partialTranscript: String = "",
    val micAmplitude: Float = 0f,
    val errorMessage: String? = null,
    val messages: List<AssistantMessage> = emptyList(),
    val routines: List<RoutineItem> = emptyList(),
    val commandLogs: List<CommandLogItem> = emptyList(),
    val telemetry: DeviceTelemetry = DeviceTelemetry(),
    val weather: WeatherSnapshot? = null,
    val preferences: UserPreferences = UserPreferences(),
    val pendingSyncCount: Int = 0,
    val totalMessageCount: Int = 0,
    val totalRoutineCount: Int = 0,
    val totalLogCount: Int = 0,
    val maintenanceWorkState: String = "Not scheduled",
    val isForegroundServiceActive: Boolean = false,
    val isWeatherRefreshing: Boolean = false
)

class AkshuViewModel(
    application: Application,
    private val container: AppContainer
) : AndroidViewModel(application) {

    private val assistantRepo = container.assistantRepository
    private val deviceRepo = container.deviceControlRepository
    private val weatherRepo = container.weatherRepository
    private val aiRepo = container.aiRepository
    private val prefsRepo = container.preferencesRepository
    private val scheduler = container.routineScheduler

    private val _phase = MutableStateFlow(AssistantPhase.IDLE)
    private val _streamingText = MutableStateFlow("")
    private val _errorMessage = MutableStateFlow<String?>(null)
    private val _telemetry = MutableStateFlow(deviceRepo.readTelemetry())
    private val _isWeatherRefreshing = MutableStateFlow(false)

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    val voiceController = VoiceAssistantController(
        context = application,
        onFinalTranscript = { spoken -> submitCommand(spoken) },
        onVoiceError = { err ->
            _errorMessage.value = err
            _phase.value = AssistantPhase.IDLE
        }
    )

    private val _latestPrefs = prefsRepo.preferencesFlow.stateIn(
        viewModelScope, SharingStarted.Eagerly, UserPreferences()
    )

    private val _messages = assistantRepo.messagesFlow.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    private val coreFlow = combine(
        _phase,
        _streamingText,
        voiceController.partialTranscript,
        voiceController.amplitude,
        _errorMessage
    ) { phase, streaming, partial, amp, error ->
        CoreUiSlice(phase, streaming, partial, amp, error)
    }

    private val dataFlow = combine(
        assistantRepo.messagesFlow,
        assistantRepo.routinesFlow,
        assistantRepo.commandLogsFlow,
        _telemetry,
        weatherRepo.latestWeatherFlow
    ) { messages, routines, logs, telemetry, weather ->
        DataUiSlice(messages, routines, logs, telemetry, weather)
    }

    private val metaFlow = combine(
        prefsRepo.preferencesFlow,
        assistantRepo.pendingSyncCountFlow,
        scheduler.observeMaintenanceState(),
        AkshuAssistantService.isRunning,
        _isWeatherRefreshing
    ) { prefs, pending, workState, fgsRunning, weatherBusy ->
        MetaUiSlice(prefs, pending, workState, fgsRunning, weatherBusy)
    }

    private val countsFlow = combine(
        assistantRepo.messageCountFlow,
        assistantRepo.routineCountFlow,
        assistantRepo.logCountFlow
    ) { msgCount, routineCount, logCount ->
        Triple(msgCount, routineCount, logCount)
    }

    val uiState: StateFlow<AkshuUiState> = combine(
        coreFlow,
        dataFlow,
        metaFlow,
        countsFlow,
        voiceController.isSpeaking
    ) { core, data, meta, counts, speaking ->
        val effectivePhase = when {
            voiceController.isListening.value -> AssistantPhase.LISTENING
            speaking && core.phase == AssistantPhase.IDLE -> AssistantPhase.SPEAKING
            else -> core.phase
        }
        AkshuUiState(
            phase = effectivePhase,
            streamingText = core.streamingText,
            partialTranscript = core.partialTranscript,
            micAmplitude = core.micAmplitude,
            errorMessage = core.errorMessage,
            messages = data.messages,
            routines = data.routines,
            commandLogs = data.logs,
            telemetry = data.telemetry,
            weather = data.weather,
            preferences = meta.prefs,
            pendingSyncCount = meta.pendingSyncCount,
            totalMessageCount = counts.first,
            totalRoutineCount = counts.second,
            totalLogCount = counts.third,
            maintenanceWorkState = meta.maintenanceState,
            isForegroundServiceActive = meta.fgsRunning,
            isWeatherRefreshing = meta.weatherBusy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AkshuUiState(telemetry = deviceRepo.readTelemetry())
    )

    init {
        scheduler.schedulePeriodicMaintenance()
        refreshTelemetry()
        viewModelScope.launch {
            if (deviceRepo.isOnline() && !_latestPrefs.value.offlineOnlyMode) {
                refreshWeather(silent = true)
            }
        }
    }

    fun refreshTelemetry() {
        _telemetry.value = deviceRepo.readTelemetry()
    }

    fun clearError() {
        _errorMessage.value = null
        if (_phase.value == AssistantPhase.ERROR) _phase.value = AssistantPhase.IDLE
    }

    fun toggleVoiceListening() {
        clearError()
        if (voiceController.isListening.value) {
            voiceController.stopListening()
            _phase.value = AssistantPhase.IDLE
        } else {
            _phase.value = AssistantPhase.LISTENING
            voiceController.startListening()
        }
    }

    fun stopSpeaking() {
        voiceController.stopSpeaking()
        if (_phase.value == AssistantPhase.SPEAKING) _phase.value = AssistantPhase.IDLE
    }

    fun submitCommand(rawInput: String) {
        val text = rawInput.trim()
        if (text.isEmpty()) return
        clearError()
        voiceController.stopSpeaking()

        viewModelScope.launch {
            val prefs = _latestPrefs.value
            val isOnline = deviceRepo.isOnline()

            // 1. Always check the zero-latency offline deterministic parser first
            val localParsed = CommandParser.parse(text)
            if (localParsed != null) {
                assistantRepo.saveMessage(MessageSender.USER, text, MessageSource.LOCAL_ENGINE)
                handleLocalDeviceAction(text, localParsed.action, localParsed.actionBadge)
                return@launch
            }

            // 2. If offline or user enforced Offline-Only mode, queue for WorkManager sync
            if (!isOnline || prefs.offlineOnlyMode) {
                assistantRepo.saveMessage(
                    sender = MessageSender.USER,
                    text = text,
                    source = MessageSource.OFFLINE_QUEUE,
                    actionLabel = "QUEUED",
                    isPendingSync = true
                )
                val notice = if (prefs.offlineOnlyMode) {
                    "Offline-only mode is active. This prompt is queued locally until you enable online AI."
                } else {
                    "You're offline. I saved this prompt to Room and scheduled WorkManager to answer once connected."
                }
                assistantRepo.saveMessage(
                    sender = MessageSender.ASSISTANT,
                    text = notice,
                    source = MessageSource.OFFLINE_QUEUE,
                    actionLabel = "ROOM QUEUE"
                )
                assistantRepo.logCommand(text, "Queued for WorkManager sync", "OFFLINE_QUEUE", true)
                scheduler.enqueueOfflinePromptSync()
                maybeSpeak(notice)
                return@launch
            }

            // 3. Online path: save user turn & stream from Gemini via Firebase AI Logic
            assistantRepo.saveMessage(MessageSender.USER, text, MessageSource.GEMINI_CLOUD)
            _phase.value = AssistantPhase.THINKING
            _streamingText.value = ""

            try {
                // First ask Gemini structured JSON classifier if the phrasing might be a device action
                val wantsActionCheck = looksLikeIndirectDeviceRequest(text)
                if (wantsActionCheck) {
                    val decision = aiRepo.classifyIntent(text)
                    val mappedCommand = decision.normalizedCommand?.let { CommandParser.parse(it) }
                    if (decision.intentType == "DEVICE_COMMAND" && mappedCommand != null) {
                        _streamingText.value = ""
                        _phase.value = AssistantPhase.IDLE
                        handleLocalDeviceAction(text, mappedCommand.action, mappedCommand.actionBadge)
                        return@launch
                    }
                }

                val fullReply = aiRepo.streamReply(
                    prompt = text,
                    recentHistory = _messages.value,
                    onChunk = { accumulated ->
                        _streamingText.value = accumulated
                        _phase.value = AssistantPhase.THINKING
                    }
                )
                _streamingText.value = ""
                if (fullReply.isNotBlank()) {
                    assistantRepo.saveMessage(
                        sender = MessageSender.ASSISTANT,
                        text = fullReply,
                        source = MessageSource.GEMINI_CLOUD,
                        actionLabel = "GEMINI AI"
                    )
                    assistantRepo.logCommand(text, "AI response (${fullReply.length} chars)", "GEMINI", true)
                    _phase.value = AssistantPhase.IDLE
                    maybeSpeak(fullReply)
                } else {
                    _phase.value = AssistantPhase.ERROR
                    _errorMessage.value = "Akshu received an empty response. Please try again."
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini request timed out", e)
                _streamingText.value = ""
                _phase.value = AssistantPhase.ERROR
                _errorMessage.value = "Request timed out. Check your connection and try again."
                assistantRepo.logCommand(text, "Timed out", "GEMINI", false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini request failed", e)
                _streamingText.value = ""
                val msg = e.localizedMessage ?: "AI service error."
                _phase.value = AssistantPhase.ERROR
                _errorMessage.value = msg
                assistantRepo.saveMessage(
                    sender = MessageSender.ASSISTANT,
                    text = "I couldn't reach Gemini right now: $msg",
                    source = MessageSource.SYSTEM,
                    actionLabel = "AI ERROR"
                )
                assistantRepo.logCommand(text, msg, "GEMINI", false)
            }
        }
    }

    private suspend fun handleLocalDeviceAction(
        commandText: String,
        action: DeviceAction,
        badge: String
    ) {
        if (action is DeviceAction.CheckWeather) {
            val result = weatherRepo.refreshWeather(
                cityName = _latestPrefs.value.weatherCity,
                latitude = _latestPrefs.value.weatherLat,
                longitude = _latestPrefs.value.weatherLon
            )
            val reply = result.fold(
                onSuccess = { w ->
                    val tag = if (w.isFromCache) "cached" else "live"
                    "${w.cityName} is ${w.temperatureC}°C with ${w.conditionLabel.lowercase()} and ${w.windSpeedKmh} km/h wind ($tag)."
                },
                onFailure = {
                    "No cached weather available yet. Connect online once to sync via Open-Meteo."
                }
            )
            assistantRepo.saveMessage(MessageSender.ASSISTANT, reply, MessageSource.LOCAL_ENGINE, "WEATHER")
            assistantRepo.logCommand(commandText, reply, "RETROFIT_CACHE", result.isSuccess)
            maybeSpeak(reply)
            return
        }

        val outcome = deviceRepo.execute(action)
        refreshTelemetry()
        assistantRepo.saveMessage(
            sender = MessageSender.ASSISTANT,
            text = outcome.message,
            source = MessageSource.LOCAL_ENGINE,
            actionLabel = outcome.badge
        )
        assistantRepo.logCommand(commandText, outcome.message, "LOCAL_ENGINE", outcome.success)
        _snackbarEvents.tryEmit(outcome.message)
        maybeSpeak(outcome.message)
    }

    fun executeDirectAction(action: DeviceAction, label: String): ActionResult {
        val outcome = deviceRepo.execute(action)
        refreshTelemetry()
        viewModelScope.launch {
            assistantRepo.logCommand(label, outcome.message, "DEVICE_UI", outcome.success)
        }
        _snackbarEvents.tryEmit(outcome.message)
        return outcome
    }

    fun setStreamVolume(streamType: Int, value: Int, label: String) {
        deviceRepo.setStreamVolume(streamType, value, label)
        refreshTelemetry()
    }

    fun addRoutine(
        title: String,
        description: String,
        triggerLabel: String,
        commandText: String,
        category: RoutineCategory
    ) {
        if (title.isBlank() || commandText.isBlank()) return
        viewModelScope.launch {
            assistantRepo.addRoutine(title, description, triggerLabel, commandText, category)
            _snackbarEvents.tryEmit("Routine \"$title\" saved offline.")
        }
    }

    fun toggleRoutine(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            assistantRepo.setRoutineEnabled(id, enabled)
        }
    }

    fun runRoutine(routine: RoutineItem) {
        viewModelScope.launch {
            assistantRepo.markRoutineRun(routine.id)
            submitCommand(routine.commandText)
        }
    }

    fun deleteRoutine(id: Long) {
        viewModelScope.launch {
            assistantRepo.deleteRoutine(id)
            _snackbarEvents.tryEmit("Routine removed.")
        }
    }

    fun runMaintenanceNow() {
        scheduler.runMaintenanceNow()
        _snackbarEvents.tryEmit("WorkManager maintenance started.")
    }

    fun refreshWeather(silent: Boolean = false) {
        viewModelScope.launch {
            _isWeatherRefreshing.value = true
            val prefs = _latestPrefs.value
            val result = weatherRepo.refreshWeather(prefs.weatherCity, prefs.weatherLat, prefs.weatherLon)
            _isWeatherRefreshing.value = false
            if (!silent) {
                result.onSuccess {
                    _snackbarEvents.tryEmit("Weather synced for ${it.cityName}.")
                }.onFailure {
                    _snackbarEvents.tryEmit("Unable to sync weather right now.")
                }
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setTtsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setTtsEnabled(enabled) }
        if (!enabled) voiceController.stopSpeaking()
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { prefsRepo.setSpeechRate(rate) }
    }

    fun setOfflineOnlyMode(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOfflineOnlyMode(enabled) }
    }

    fun setWeatherCity(name: String, lat: Double, lon: Double) {
        viewModelScope.launch {
            prefsRepo.setWeatherCity(name, lat, lon)
            if (deviceRepo.isOnline()) {
                weatherRepo.refreshWeather(name, lat, lon)
            }
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            assistantRepo.clearHistory()
            _snackbarEvents.tryEmit("Local Room history cleared.")
        }
    }

    fun setMediaVolumePercent(percent: Int) {
        val max = _telemetry.value.mediaMaxVolume.coerceAtLeast(1)
        val raw = ((percent.coerceIn(0, 100) / 100f) * max).toInt()
        setStreamVolume(AudioManager.STREAM_MUSIC, raw, "Media volume")
    }

    private fun maybeSpeak(text: String) {
        if (_latestPrefs.value.ttsEnabled) {
            voiceController.speak(text, _latestPrefs.value.speechRate)
        }
    }

    private fun looksLikeIndirectDeviceRequest(text: String): Boolean {
        val lower = text.lowercase()
        val keywords = listOf(
            "dark", "bright", "loud", "quiet", "silent", "torch", "light",
            "remind", "timer", "alarm", "song", "music", "track", "wifi",
            "bluetooth", "volume", "battery", "weather", "call", "dial", "text", "message"
        )
        return keywords.any { it in lower }
    }

    override fun onCleared() {
        voiceController.release()
        super.onCleared()
    }

    private data class CoreUiSlice(
        val phase: AssistantPhase,
        val streamingText: String,
        val partialTranscript: String,
        val micAmplitude: Float,
        val errorMessage: String?
    )

    private data class DataUiSlice(
        val messages: List<AssistantMessage>,
        val routines: List<RoutineItem>,
        val logs: List<CommandLogItem>,
        val telemetry: DeviceTelemetry,
        val weather: WeatherSnapshot?
    )

    private data class MetaUiSlice(
        val prefs: UserPreferences,
        val pendingSyncCount: Int,
        val maintenanceState: String,
        val fgsRunning: Boolean,
        val weatherBusy: Boolean
    )

    companion object {
        fun factory(application: Application, container: AppContainer): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return AkshuViewModel(application, container) as T
                }
            }
        }
    }
}
