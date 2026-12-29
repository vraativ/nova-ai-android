package com.novaai.assistant.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.novaai.assistant.core.CompanionPreset
import com.novaai.assistant.core.VoiceState
import kotlin.math.PI
import kotlin.math.sin

/**
 * Calm, rock-steady 3D orb companion visualizer.
 * The orb itself stays grounded (no jitter/vibration), while the surrounding gyro halo
 * and masked live RMS equalizer animate smoothly during Listening / Thinking / Speaking.
 */
@Composable
fun OrbVisualizer(
    companion: CompanionPreset,
    voiceState: VoiceState,
    amplitude: Float,
    size: Dp = 240.dp,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "orb_halo")
    val orbitDeg by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (voiceState == VoiceState.THINKING) 2800 else 12000,
                easing = LinearEasing
            )
        ),
        label = "orbit"
    )
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val safeAmp = amplitude.coerceIn(0f, 1f)
    val activeGlow = when (voiceState) {
        VoiceState.SPEAKING -> 0.55f + safeAmp * 0.45f
        VoiceState.LISTENING -> 0.35f + safeAmp * 0.40f
        VoiceState.THINKING -> 0.45f + pulse * 0.25f
        VoiceState.CONNECTING -> 0.25f + pulse * 0.30f
        VoiceState.ERROR -> 0.35f
        VoiceState.IDLE -> 0.18f + pulse * 0.08f
    }
    val glowColor = if (voiceState == VoiceState.ERROR) NovaColors.Rose else companion.accentColor

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // Ambient radial aura + rotating gyro arc ring
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        glowColor.copy(alpha = activeGlow * 0.48f),
                        companion.secondaryColor.copy(alpha = activeGlow * 0.18f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius
                )
            )
            val ringPad = radius * 0.08f
            val ringSize = Size((radius - ringPad) * 2f, (radius - ringPad) * 2f)
            val topLeft = Offset(center.x - radius + ringPad, center.y - radius + ringPad)
            drawArc(
                color = glowColor.copy(alpha = 0.25f + activeGlow * 0.45f),
                startAngle = orbitDeg,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = topLeft,
                size = ringSize,
                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = companion.secondaryColor.copy(alpha = 0.20f + activeGlow * 0.35f),
                startAngle = orbitDeg + 180f,
                sweepAngle = 80f,
                useCenter = false,
                topLeft = topLeft,
                size = ringSize,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // Grounded 3D orb artwork
        Image(
            painter = painterResource(id = companion.drawableRes),
            contentDescription = "${companion.name} 3D companion orb",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(size * 0.78f)
                .clip(CircleShape)
        )

        // Obsidian-masked RMS live equalizer pill along the lower equator
        if (voiceState == VoiceState.SPEAKING || voiceState == VoiceState.LISTENING || voiceState == VoiceState.THINKING) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = size * 0.18f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(NovaColors.Void.copy(alpha = 0.84f))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center
            ) {
                VoiceEqualizerBars(
                    barCount = 7,
                    color = glowColor,
                    amplitude = when (voiceState) {
                        VoiceState.SPEAKING -> safeAmp.coerceAtLeast(0.28f)
                        VoiceState.LISTENING -> safeAmp.coerceAtLeast(0.18f)
                        else -> 0.22f
                    },
                    phase = orbitDeg / 360f
                )
            }
        }
    }
}

@Composable
fun VoiceEqualizerBars(
    barCount: Int = 5,
    color: Color,
    amplitude: Float,
    phase: Float,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.height(22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val mid = (barCount - 1) / 2f
        for (i in 0 until barCount) {
            val weight = 1f - (kotlin.math.abs(i - mid) / (mid + 0.8f))
            val wave = 0.55f + 0.45f * sin((phase * 4f * PI + i * 0.85f).toFloat())
            val heightFraction = (0.22f + amplitude * weight * wave * 0.85f).coerceIn(0.2f, 1f)
            Canvas(
                modifier = Modifier
                    .width(4.dp)
                    .height(22.dp)
            ) {
                val barH = this.size.height * heightFraction
                val top = (this.size.height - barH) / 2f
                drawRoundRect(
                    color = color,
                    topLeft = Offset(0f, top),
                    size = Size(this.size.width, barH),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
            if (i < barCount - 1) Spacer(modifier = Modifier.width(4.dp))
        }
    }
}
