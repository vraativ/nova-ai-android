package com.novaai.assistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novaai.assistant.BuildConfig
import com.novaai.assistant.core.CompanionPreset
import com.novaai.assistant.core.TranscriptMessage
import com.novaai.assistant.core.VoiceState

@Composable
fun HomeScreen(
    selectedCompanion: CompanionPreset,
    onSelectCompanion: (CompanionPreset) -> Unit,
    voiceState: VoiceState,
    statusText: String,
    amplitude: Float,
    overlayRunning: Boolean,
    mcpRunning: Boolean,
    screenControlEnabled: Boolean,
    screenControlSupported: Boolean,
    recentMessages: List<TranscriptMessage>,
    onStartLive: () -> Unit,
    onToggleOverlay: () -> Unit,
    onToggleMcp: () -> Unit,
    onOpenAccessibility: () -> Unit
) {
    val initialPage = CompanionPreset.ALL.indexOfFirst { it.id == selectedCompanion.id }.coerceAtLeast(0)
    val pagerState = rememberPagerState(initialPage = initialPage, pageCount = { CompanionPreset.ALL.size })

    LaunchedEffect(pagerState.currentPage) {
        val picked = CompanionPreset.ALL[pagerState.currentPage]
        if (picked.id != selectedCompanion.id) {
            onSelectCompanion(picked)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(NovaColors.Void, Color(0xFF0A1020), NovaColors.Void)
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header row
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "NOVA AI",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.8.sp,
                    color = NovaColors.TextPrimary
                )
                Text(
                    text = if (BuildConfig.ENABLE_SCREEN_CONTROL) "Sideload • Full Companion" else "VoiceLite • Play Protect Safe",
                    fontSize = 12.sp,
                    color = NovaColors.TextSecondary
                )
            }
            StatusPill(
                label = voiceState.label,
                color = when (voiceState) {
                    VoiceState.SPEAKING -> selectedCompanion.accentColor
                    VoiceState.LISTENING -> NovaColors.Emerald
                    VoiceState.THINKING -> NovaColors.Violet
                    VoiceState.ERROR -> NovaColors.Rose
                    else -> NovaColors.TextSecondary
                }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Swipeable 3D Companion Carousel
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 24.dp),
            pageSpacing = 16.dp,
            modifier = Modifier.fillMaxWidth()
        ) { page ->
            val preset = CompanionPreset.ALL[page]
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                OrbVisualizer(
                    companion = preset,
                    voiceState = if (preset.id == selectedCompanion.id) voiceState else VoiceState.IDLE,
                    amplitude = if (preset.id == selectedCompanion.id) amplitude else 0f,
                    size = 248.dp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = preset.name,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = NovaColors.TextPrimary
                )
                Text(
                    text = preset.subtitle,
                    fontSize = 12.sp,
                    color = NovaColors.TextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Carousel dots
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(CompanionPreset.ALL.size) { idx ->
                val active = pagerState.currentPage == idx
                Box(
                    modifier = Modifier
                        .height(6.dp)
                        .width(if (active) 22.dp else 6.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) selectedCompanion.accentColor else NovaColors.SurfaceStroke
                        )
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Primary Start Live CTA
        Button(
            onClick = onStartLive,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = RoundedCornerShape(18.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = selectedCompanion.accentColor,
                contentColor = NovaColors.Void
            )
        ) {
            Icon(Icons.Rounded.Mic, contentDescription = null)
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = if (voiceState == VoiceState.LISTENING || voiceState == VoiceState.SPEAKING) {
                    "Open Live Voice Call"
                } else {
                    "Start Live Voice with ${selectedCompanion.name}"
                },
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = statusText,
            fontSize = 12.sp,
            color = NovaColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(18.dp))

        // Quick Control Tiles
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickTile(
                title = "Floating Orb",
                subtitle = if (overlayRunning) "Active on screen" else "Tap to launch",
                icon = Icons.Rounded.Layers,
                active = overlayRunning,
                accent = selectedCompanion.accentColor,
                modifier = Modifier.weight(1f),
                onClick = onToggleOverlay
            )
            QuickTile(
                title = "Screen Control",
                subtitle = when {
                    !screenControlSupported -> "VoiceLite build"
                    screenControlEnabled -> "Accessibility ON"
                    else -> "Tap to enable"
                },
                icon = Icons.Rounded.TouchApp,
                active = screenControlEnabled,
                accent = NovaColors.Emerald,
                modifier = Modifier.weight(1f),
                onClick = onOpenAccessibility
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            QuickTile(
                title = "MCP Bridge",
                subtitle = if (mcpRunning) "127.0.0.1 active" else "Tap to start",
                icon = Icons.Rounded.Router,
                active = mcpRunning,
                accent = NovaColors.Violet,
                modifier = Modifier.weight(1f),
                onClick = onToggleMcp
            )
            QuickTile(
                title = "Gemini Live",
                subtitle = "v1beta • Fola",
                icon = Icons.Rounded.AutoAwesome,
                active = voiceState == VoiceState.LISTENING || voiceState == VoiceState.SPEAKING,
                accent = NovaColors.Amber,
                modifier = Modifier.weight(1f),
                onClick = onStartLive
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Recent conversation preview card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = NovaColors.Surface,
            border = BorderStroke(1.dp, NovaColors.SurfaceStroke)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "Recent Memory & Chat",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NovaColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(8.dp))
                val latest = recentMessages.takeLast(2)
                if (latest.isEmpty()) {
                    Text(
                        text = "No conversations yet. Start Live Voice or send a prompt in the Live tab.",
                        fontSize = 13.sp,
                        color = NovaColors.TextSecondary
                    )
                } else {
                    latest.forEach { msg ->
                        Text(
                            text = "${if (msg.role == "user") "You" else selectedCompanion.name}: ${msg.text}",
                            fontSize = 13.sp,
                            color = if (msg.role == "user") NovaColors.TextPrimary else selectedCompanion.accentColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun StatusPill(label: String, color: Color) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = color)
    }
}

@Composable
private fun QuickTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    active: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = if (active) accent.copy(alpha = 0.12f) else NovaColors.Surface,
        border = BorderStroke(1.dp, if (active) accent.copy(alpha = 0.55f) else NovaColors.SurfaceStroke)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (active) accent else NovaColors.TextSecondary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = NovaColors.TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                color = if (active) accent else NovaColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
