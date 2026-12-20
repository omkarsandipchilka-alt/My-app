package com.example.data.repository

import android.util.Log
import com.example.domain.AssistantMessage
import com.example.domain.MessageSender
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AiRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class StructuredIntentDecision(
    val normalizedCommand: String?,
    val spokenReply: String,
    val intentType: String
)

/**
 * Gemini AI repository backed by Firebase AI Logic (`Firebase.ai`) and App Check.
 * Uses `gemini-4-hydrogen` (ThinkingLevel.LOW) with automatic split-timeout failover
 * to `gemini-3.5-flash-lite` (ThinkingLevel.MINIMAL).
 */
class AiRepository {

    private val assistantSystemInstruction = content {
        text(
            "You are Akshu, a concise, calm, privacy-first personal Android voice assistant " +
                "and device controller. Keep responses under 3 short sentences so they sound " +
                "natural when spoken aloud via TextToSpeech. Never use markdown asterisks or " +
                "bullet symbols unless the user explicitly asks for a list. " +
                "If the user asks to control the phone (flashlight, volume, timer, alarm, call, " +
                "SMS, media, Wi-Fi, Bluetooth, display settings), explain clearly that they can " +
                "trigger it directly or rephrase as a short command."
        )
    }

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = assistantSystemInstruction,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryChatModel by lazy {
        createChatModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackChatModel by lazy {
        createChatModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private val intentSchema = Schema.obj(
        properties = mapOf(
            "intentType" to Schema.enumeration(
                values = listOf("CHAT", "DEVICE_COMMAND"),
                description = "Whether the user intends a phone action or a conversational answer."
            ),
            "normalizedCommand" to Schema.string(
                description = "If DEVICE_COMMAND, output one concise command like 'turn on flashlight', 'set volume to 50%', 'set timer for 5 minutes', 'open wifi settings', 'check battery', or 'check weather'.",
                nullable = true
            ),
            "spokenReply" to Schema.string(
                description = "A concise spoken answer under 2 sentences with no markdown."
            )
        ),
        optionalProperties = listOf("normalizedCommand")
    )

    private fun createIntentModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text(
                    "Classify the user message for the Akshu Android assistant. " +
                        "Only return DEVICE_COMMAND when the user genuinely wants to control " +
                        "flashlight, volume, timer, alarm, dialer, SMS, media playback, Wi-Fi, " +
                        "Bluetooth, display settings, battery, or weather. Otherwise return CHAT."
                )
            },
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = intentSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryIntentModel by lazy {
        createIntentModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackIntentModel by lazy {
        createIntentModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    /**
     * Streams a multi-turn Gemini reply with automatic failover.
     */
    suspend fun streamReply(
        prompt: String,
        recentHistory: List<AssistantMessage>,
        onChunk: (accumulatedText: String) -> Unit
    ): String {
        val historyContent = recentHistory
            .takeLast(8)
            .filter { it.text.isNotBlank() && !it.isPendingSync }
            .map { msg ->
                val role = if (msg.sender == MessageSender.USER) "user" else "model"
                content(role) { text(msg.text) }
            }

        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val chat = model.startChat(history = historyContent)
            val buffer = StringBuilder()
            chat.sendMessageStream(prompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString().trim()
        }
    }

    /**
     * Structured JSON intent classifier used for natural-language requests before falling back to chat.
     */
    suspend fun classifyIntent(prompt: String): StructuredIntentDecision {
        val rawJson = runWithFallback(primaryIntentModel, fallbackIntentModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (rawJson.isBlank()) {
            return StructuredIntentDecision(null, "", "CHAT")
        }
        val json = JSONObject(rawJson)
        val intentType = json.optString("intentType", "CHAT")
        val normalized = if (json.isNull("normalizedCommand")) null else json.optString("normalizedCommand").takeIf { it.isNotBlank() }
        val reply = json.optString("spokenReply", "")
        return StructuredIntentDecision(
            normalizedCommand = normalized,
            spokenReply = reply,
            intentType = intentType
        )
    }

    /**
     * Unary reply for WorkManager offline-queue sync when connectivity returns.
     */
    suspend fun generateSingleReply(prompt: String): String {
        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString().trim()
        }
    }
}
