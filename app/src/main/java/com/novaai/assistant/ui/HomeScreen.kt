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
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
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
    onQuickMic: () -> Unit,
    onToggleOverlay: () -> Unit,
    onToggleMcp: () -> Unit,
    onToggleTorch: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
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
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "NOVA AI v2.0",
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.6.sp,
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

        // Smart Restricted Setting Unlock Helper Card (shown when Accessibility is OFF on sideload)
        if (screenControlSupported && !screenControlEnabled) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = NovaColors.Amber.copy(alpha = 0.11f),
                border = BorderStroke(1.dp, NovaColors.Amber.copy(alpha = 0.55f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.LockOpen, contentDescription = null, tint = NovaColors.Amber, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Restricted setting दिख रहा है? (20 सेकंड फ़िक्स)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = NovaColors.Amber
                        )
                    }
                    Text(
                        text = "1) नीचे 'Unlock App Info' दबाओ → ऊपर दाएँ ⋮ → Allow restricted settings ऑन करो।\n2) फिर 'Enable Screen Control' दबाकर Nova AI ON कर दो।",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = NovaColors.TextPrimary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenAppInfo()
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = NovaColors.Amber, contentColor = NovaColors.Void),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("1. Unlock App Info", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenAccessibility()
                            },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, NovaColors.Emerald),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("2. Accessibility", fontSize = 12.sp, color = NovaColors.Emerald)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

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
                    size = 232.dp
                )
                Spacer(modifier = Modifier.height(4.dp))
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

        Spacer(modifier = Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            repeat(CompanionPreset.ALL.size) { idx ->
                val active = pagerState.currentPage == idx
                Box(
                    modifier = Modifier
                        .height(6.dp)
                        .width(if (active) 22.dp else 6.dp)
                        .clip(CircleShape)
                        .background(if (active) selectedCompanion.accentColor else NovaColors.SurfaceStroke)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Primary CTA row: Live Voice (Gemini) + Quick Mic (Works even WITHOUT API Key!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onStartLive()
                },
                modifier = Modifier
                    .weight(1.4f)
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = selectedCompanion.accentColor,
                    contentColor = NovaColors.Void
                )
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Live Voice", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            OutlinedButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onQuickMic()
                },
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, NovaColors.Emerald.copy(alpha = 0.7f))
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null, tint = NovaColors.Emerald, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Quick Mic", color = NovaColors.Emerald, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = statusText,
            fontSize = 12.sp,
            color = NovaColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Quick Control Tiles
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickTile(
                title = "Floating Orb",
                subtitle = if (overlayRunning) "Active • Quick Dock" else "Tap to launch",
                icon = Icons.Rounded.Layers,
                active = overlayRunning,
                accent = selectedCompanion.accentColor,
                modifier = Modifier.weight(1f),
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleOverlay()
                }
            )
            QuickTile(
                title = "Screen Control",
                subtitle = when {
                    !screenControlSupported -> "VoiceLite build"
                    screenControlEnabled -> "Ready ✓"
                    else -> "Tap to enable"
                },
                icon = Icons.Rounded.TouchApp,
                active = screenControlEnabled,
                accent = NovaColors.Emerald,
                modifier = Modifier.weight(1f),
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onOpenAccessibility()
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            QuickTile(
                title = "MCP Bridge",
                subtitle = if (mcpRunning) "127.0.0.1 active" else "Tap to start",
                icon = Icons.Rounded.Router,
                active = mcpRunning,
                accent = NovaColors.Violet,
                modifier = Modifier.weight(1f),
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleMcp()
                }
            )
            QuickTile(
                title = "Flashlight",
                subtitle = "Instant torch toggle",
                icon = Icons.Rounded.FlashlightOn,
                active = false,
                accent = NovaColors.Amber,
                modifier = Modifier.weight(1f),
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleTorch()
                }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = NovaColors.Surface,
            border = BorderStroke(1.dp, NovaColors.SurfaceStroke)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Recent Memory & Chat",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = NovaColors.TextPrimary
                )
                Spacer(modifier = Modifier.height(6.dp))
                val latest = recentMessages.takeLast(3)
                if (latest.isEmpty()) {
                    Text(
                        text = "Try Quick Mic: 'Torch jalao', 'YouTube kholo', 'Battery', 'Alarm 7:30', ya 'Show numbers'!",
                        fontSize = 12.sp,
                        color = NovaColors.TextSecondary
                    )
                } else {
                    latest.forEach { msg ->
                        Text(
                            text = "${if (msg.role == "user") "You" else selectedCompanion.name}: ${msg.text}",
                            fontSize = 12.sp,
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
        color = if (active) accent.copy(alpha = 0.13f) else NovaColors.Surface,
        border = BorderStroke(1.dp, if (active) accent.copy(alpha = 0.55f) else NovaColors.SurfaceStroke)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = if (active) accent else NovaColors.TextSecondary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = NovaColors.TextPrimary)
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
