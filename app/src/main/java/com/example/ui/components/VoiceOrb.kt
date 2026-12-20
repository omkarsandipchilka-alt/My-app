package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.AssistantPhase
import kotlin.math.PI
import kotlin.math.sin

/**
 * Interactive acoustic orb combining the bundled hardware studio sphere artwork
 * with live animated Canvas telemetry rings and real microphone RMS breathing.
 */
@Composable
fun AkshuVoiceOrb(
    phase: AssistantPhase,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 188.dp
) {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error

    val ringColor = when (phase) {
        AssistantPhase.LISTENING -> primary
        AssistantPhase.THINKING -> secondary
        AssistantPhase.SPEAKING -> tertiary
        AssistantPhase.ERROR -> errorColor
        AssistantPhase.IDLE -> primary.copy(alpha = 0.65f)
    }

    val infinite = rememberInfiniteTransition(label = "orb_transition")
    val spinAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (phase == AssistantPhase.THINKING) 2400 else 12000,
                easing = LinearEasing
            )
        ),
        label = "orb_spin"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )
    val smoothedAmp by animateFloatAsState(
        targetValue = when (phase) {
            AssistantPhase.LISTENING -> amplitude.coerceIn(0.1f, 1f)
            AssistantPhase.SPEAKING -> 0.55f
            AssistantPhase.THINKING -> 0.35f
            else -> 0f
        },
        animationSpec = spring(stiffness = 280f),
        label = "orb_amp"
    )

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = ringColor),
                onClick = onClick
            )
            .testTag("akshu_voice_orb"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val maxR = this.size.minDimension / 2f

            // Ambient radial halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = 0.24f + smoothedAmp * 0.22f),
                        ringColor.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR
                ),
                radius = maxR,
                center = center
            )

            // Outer pulsing acoustic ring
            val outerRingR = maxR * (0.80f + smoothedAmp * 0.14f) * (if (phase == AssistantPhase.IDLE) 1f else pulse * 0.96f)
            drawCircle(
                color = ringColor.copy(alpha = 0.45f),
                radius = outerRingR.coerceAtMost(maxR - 2.dp.toPx()),
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Rotating arc segment during active states
            rotate(degrees = spinAngle, pivot = center) {
                val arcDiameter = maxR * 1.66f
                val topLeft = Offset(center.x - arcDiameter / 2f, center.y - arcDiameter / 2f)
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(Color.Transparent, ringColor, secondary, Color.Transparent),
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = if (phase == AssistantPhase.THINKING) 140f else 85f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(arcDiameter, arcDiameter),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }

        // Bundled precision acoustic sphere artwork
        val coreScale = 1f + smoothedAmp * 0.06f
        Image(
            painter = painterResource(id = R.drawable.img_akshu_orb_core),
            contentDescription = stringResource(id = R.string.cd_akshu_orb),
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size * 0.72f)
                .scale(coreScale)
                .clip(CircleShape)
        )
    }
}

/**
 * Compact multi-bar live waveform reacting to real microphone RMS or AI activity.
 */
@Composable
fun AkshuWaveformStrip(
    phase: AssistantPhase,
    amplitude: Float,
    modifier: Modifier = Modifier
) {
    val activeColor = when (phase) {
        AssistantPhase.LISTENING -> MaterialTheme.colorScheme.primary
        AssistantPhase.THINKING -> MaterialTheme.colorScheme.secondary
        AssistantPhase.SPEAKING -> MaterialTheme.colorScheme.tertiary
        AssistantPhase.ERROR -> MaterialTheme.colorScheme.error
        AssistantPhase.IDLE -> MaterialTheme.colorScheme.outlineVariant
    }

    val infinite = rememberInfiniteTransition(label = "wave_strip")
    val phaseShift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing)
        ),
        label = "wave_phase"
    )

    Canvas(modifier = modifier) {
        val barCount = 19
        val spacing = this.size.width / barCount
        val barWidth = (spacing * 0.42f).coerceAtLeast(3.dp.toPx())
        val centerY = this.size.height / 2f

        for (i in 0 until barCount) {
            val edgeFactor = 1f - kotlin.math.abs(i - barCount / 2f) / (barCount / 2f)
            val baseHeight = when (phase) {
                AssistantPhase.LISTENING -> {
                    val osc = (sin(phaseShift + i * 0.65f) + 1f) / 2f
                    (0.18f + (amplitude.coerceIn(0.12f, 1f) * osc * 0.82f)) * (0.45f + 0.55f * edgeFactor)
                }
                AssistantPhase.THINKING -> {
                    val osc = (sin(phaseShift * 1.3f + i * 0.55f) + 1f) / 2f
                    (0.16f + osc * 0.52f) * (0.5f + 0.5f * edgeFactor)
                }
                AssistantPhase.SPEAKING -> {
                    val osc = (sin(phaseShift * 1.6f + i * 0.8f) + 1f) / 2f
                    (0.20f + osc * 0.72f) * (0.4f + 0.6f * edgeFactor)
                }
                else -> 0.14f + 0.10f * edgeFactor
            }
            val barHeight = (this.size.height * baseHeight).coerceAtLeast(4.dp.toPx())
            val x = i * spacing + (spacing - barWidth) / 2f
            drawRoundRect(
                color = activeColor.copy(alpha = 0.45f + 0.55f * edgeFactor),
                topLeft = Offset(x, centerY - barHeight / 2f),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
