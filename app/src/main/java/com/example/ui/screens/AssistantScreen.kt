package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.AssistantMessage
import com.example.domain.AssistantPhase
import com.example.domain.MessageSender
import com.example.domain.MessageSource
import com.example.ui.components.AkshuVoiceOrb
import com.example.ui.components.AkshuWaveformStrip
import com.example.ui.components.MessageBubbleCard
import com.example.ui.components.StatusPill
import com.example.ui.viewmodel.AkshuUiState

private data class QuickPrompt(
    val label: String,
    val command: String,
    val icon: ImageVector
)

private val quickPrompts = listOf(
    QuickPrompt("Flashlight", "Toggle flashlight", Icons.Rounded.FlashlightOn),
    QuickPrompt("5m Timer", "Set timer for 5 minutes", Icons.Rounded.Timer),
    QuickPrompt("Battery", "Check battery", Icons.Rounded.BatteryChargingFull),
    QuickPrompt("Weather", "What's the weather?", Icons.Rounded.Cloud),
    QuickPrompt("Wi-Fi", "Open Wi-Fi settings", Icons.Rounded.Wifi),
    QuickPrompt("Volume 50%", "Set volume to 50%", Icons.Rounded.VolumeUp)
)

@Composable
fun AssistantScreen(
    state: AkshuUiState,
    onMicClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSendCommand: (String) -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val totalItems = state.messages.size + if (state.streamingText.isNotEmpty()) 1 else 0
    LaunchedEffect(totalItems) {
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
        }
    }

    val isOnlineEffective = state.telemetry.isOnline && !state.preferences.offlineOnlyMode

    val statusText = when (state.phase) {
        AssistantPhase.LISTENING -> stringResource(R.string.status_listening)
        AssistantPhase.THINKING -> stringResource(R.string.status_thinking)
        AssistantPhase.SPEAKING -> stringResource(R.string.status_speaking)
        else -> if (isOnlineEffective) stringResource(R.string.status_online)
        else stringResource(R.string.status_offline)
    }

    val statusAccent = when (state.phase) {
        AssistantPhase.LISTENING -> MaterialTheme.colorScheme.primary
        AssistantPhase.THINKING -> MaterialTheme.colorScheme.secondary
        AssistantPhase.SPEAKING -> MaterialTheme.colorScheme.tertiary
        AssistantPhase.ERROR -> MaterialTheme.colorScheme.error
        AssistantPhase.IDLE -> if (isOnlineEffective) MaterialTheme.colorScheme.secondary
        else MaterialTheme.colorScheme.tertiary
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.Center)
                .imePadding()
        ) {
            // Top Brand Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.akshu_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (state.phase == AssistantPhase.SPEAKING) {
                        IconButton(
                            onClick = onStopSpeaking,
                            modifier = Modifier.testTag("stop_speaking_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = stringResource(R.string.cd_stop_speaking),
                                tint = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                    StatusPill(label = statusText, accentColor = statusAccent)
                }
            }

            // Dismissible Error Notice
            AnimatedVisibility(
                visible = !state.errorMessage.isNullOrBlank(),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = onDismissError,
                            modifier = Modifier.testTag("dismiss_error_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss error",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Main Conversation / Hero Orb Space
            if (state.messages.isEmpty() && state.streamingText.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    AkshuVoiceOrb(
                        phase = state.phase,
                        amplitude = state.micAmplitude,
                        onClick = onMicClick,
                        size = 204.dp
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    AkshuWaveformStrip(
                        phase = state.phase,
                        amplitude = state.micAmplitude,
                        modifier = Modifier
                            .fillMaxWidth(0.65f)
                            .height(28.dp)
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = when {
                            state.partialTranscript.isNotBlank() -> state.partialTranscript
                            state.phase == AssistantPhase.LISTENING -> "Listening for your command…"
                            else -> "Tap the orb and speak"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (isOnlineEffective) {
                            "Device controls run offline instantaneously. Open-ended questions stream live via Gemini."
                        } else {
                            "Offline engine active for hardware, media, timers, dialer, SMS, and settings."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (state.pendingSyncCount > 0) {
                        Spacer(modifier = Modifier.height(12.dp))
                        StatusPill(
                            label = "${state.pendingSyncCount} QUEUED FOR SYNC",
                            accentColor = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            } else {
                // Compact Voice Header Bar when chat is active
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        AkshuVoiceOrb(
                            phase = state.phase,
                            amplitude = state.micAmplitude,
                            onClick = onMicClick,
                            size = 56.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    state.partialTranscript.isNotBlank() -> state.partialTranscript
                                    state.phase == AssistantPhase.LISTENING -> "Listening…"
                                    state.phase == AssistantPhase.THINKING -> "Streaming from Gemini…"
                                    state.phase == AssistantPhase.SPEAKING -> "Speaking reply…"
                                    else -> "Tap orb to talk or type below"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            AkshuWaveformStrip(
                                phase = state.phase,
                                amplitude = state.micAmplitude,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(14.dp)
                            )
                        }
                        if (state.pendingSyncCount > 0) {
                            StatusPill(
                                label = "${state.pendingSyncCount} Q",
                                accentColor = MaterialTheme.colorScheme.tertiary,
                                showDot = false
                            )
                        }
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = state.messages,
                        key = { it.id }
                    ) { msg ->
                        MessageBubbleCard(message = msg)
                    }
                    if (state.streamingText.isNotEmpty()) {
                        item(key = "streaming_message") {
                            MessageBubbleCard(
                                message = AssistantMessage(
                                    id = -1L,
                                    sender = MessageSender.ASSISTANT,
                                    text = state.streamingText,
                                    source = MessageSource.GEMINI_CLOUD,
                                    actionLabel = "STREAMING"
                                )
                            )
                        }
                    }
                }
            }

            // Quick Action Chips
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(quickPrompts) { prompt ->
                    AssistChip(
                        onClick = { onSendCommand(prompt.command) },
                        label = {
                            Text(
                                text = prompt.label,
                                style = MaterialTheme.typography.labelLarge
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = prompt.icon,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.testTag("quick_chip_${prompt.label.lowercase().replace(" ", "_")}")
                    )
                }
            }

            // Bottom Composer Row
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onMicClick,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (state.phase == AssistantPhase.LISTENING) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                Color.Transparent
                            },
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("composer_mic_button")
                    ) {
                        Icon(
                            imageVector = if (state.phase == AssistantPhase.LISTENING) {
                                Icons.Rounded.Stop
                            } else {
                                Icons.Rounded.Mic
                            },
                            contentDescription = stringResource(R.string.cd_voice_mic)
                        )
                    }

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { inputText = it },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.hint_command_input),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (inputText.isNotBlank()) {
                                    onSendCommand(inputText)
                                    inputText = ""
                                }
                            }
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            cursorColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("command_input_field")
                    )

                    FilledIconButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                onSendCommand(inputText)
                                inputText = ""
                            }
                        },
                        enabled = inputText.isNotBlank(),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.testTag("send_command_button")
                    ) {
                        Icon(
                            imageVector = if (inputText.isBlank()) Icons.Rounded.AutoAwesome else Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.cd_send_command),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}
