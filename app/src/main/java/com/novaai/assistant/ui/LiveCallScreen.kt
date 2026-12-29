package com.novaai.assistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novaai.assistant.core.CompanionPreset
import com.novaai.assistant.core.PendingSafetyAction
import com.novaai.assistant.core.TranscriptMessage
import com.novaai.assistant.core.VoiceState

@Composable
fun LiveCallScreen(
    companion: CompanionPreset,
    voiceState: VoiceState,
    statusText: String,
    amplitude: Float,
    muted: Boolean,
    liveUserCaption: String,
    liveModelCaption: String,
    messages: List<TranscriptMessage>,
    pendingSafety: PendingSafetyAction?,
    onStartLive: () -> Unit,
    onStopLive: () -> Unit,
    onQuickMic: () -> Unit,
    onToggleMute: () -> Unit,
    onInterrupt: () -> Unit,
    onClearChat: () -> Unit,
    onSendPrompt: (String) -> Unit,
    onConfirmSafety: () -> Unit,
    onDismissSafety: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val isLive = voiceState == VoiceState.CONNECTING ||
        voiceState == VoiceState.LISTENING ||
        voiceState == VoiceState.THINKING ||
        voiceState == VoiceState.SPEAKING

    val quickChips = remember {
        listOf(
            "Torch jalao",
            "Battery",
            "YouTube kholo",
            "Show numbers",
            "Read screen",
            "Scroll down",
            "Time kya hai"
        )
    }

    LaunchedEffect(messages.size, liveModelCaption, liveUserCaption) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
        }
    }

    if (pendingSafety != null) {
        AlertDialog(
            onDismissRequest = onDismissSafety,
            containerColor = NovaColors.SurfaceRaised,
            title = { Text(pendingSafety.actionTitle, color = NovaColors.TextPrimary) },
            text = { Text(pendingSafety.reason, color = NovaColors.TextSecondary) },
            confirmButton = {
                Button(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onConfirmSafety()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = NovaColors.Rose)
                ) {
                    Text("Confirm Tap", color = NovaColors.TextPrimary)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissSafety) {
                    Text("Cancel", color = NovaColors.TextSecondary)
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NovaColors.Void)
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Live • ${companion.name}",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = NovaColors.TextPrimary
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusPill(
                    label = voiceState.label,
                    color = when (voiceState) {
                        VoiceState.SPEAKING -> companion.accentColor
                        VoiceState.LISTENING -> NovaColors.Emerald
                        VoiceState.THINKING -> NovaColors.Violet
                        VoiceState.ERROR -> NovaColors.Rose
                        else -> NovaColors.TextSecondary
                    }
                )
                IconButton(onClick = onClearChat) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear chat", tint = NovaColors.TextSecondary)
                }
            }
        }

        OrbVisualizer(
            companion = companion,
            voiceState = voiceState,
            amplitude = amplitude,
            size = 166.dp
        )
        Text(text = statusText, fontSize = 12.sp, color = NovaColors.TextSecondary)

        Spacer(modifier = Modifier.height(6.dp))

        if (liveUserCaption.isNotEmpty() || liveModelCaption.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = NovaColors.SurfaceRaised,
                border = BorderStroke(1.dp, companion.accentColor.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    if (liveUserCaption.isNotEmpty()) {
                        Text("You: $liveUserCaption", fontSize = 12.sp, color = NovaColors.TextPrimary)
                    }
                    if (liveModelCaption.isNotEmpty()) {
                        Text("${companion.name}: $liveModelCaption", fontSize = 13.sp, color = companion.accentColor)
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }

        // Conversation list
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isUser = msg.role == "user"
                val isSystem = msg.role == "system"
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = when {
                        isSystem -> Alignment.Center
                        isUser -> Alignment.CenterEnd
                        else -> Alignment.CenterStart
                    }
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = when {
                            isSystem -> NovaColors.SurfaceRaised.copy(alpha = 0.72f)
                            isUser -> companion.secondaryColor.copy(alpha = 0.30f)
                            else -> NovaColors.Surface
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isUser) companion.secondaryColor.copy(alpha = 0.5f) else NovaColors.SurfaceStroke
                        )
                    ) {
                        Text(
                            text = msg.text,
                            fontSize = if (isSystem) 11.sp else 13.sp,
                            color = if (isSystem) NovaColors.TextSecondary else NovaColors.TextPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Quick command chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            quickChips.forEach { chip ->
                AssistChip(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSendPrompt(chip)
                    },
                    label = { Text(chip, fontSize = 11.sp) },
                    colors = AssistChipDefaults.assistChipColors(
                        containerColor = NovaColors.Surface,
                        labelColor = NovaColors.TextPrimary
                    ),
                    border = BorderStroke(1.dp, NovaColors.SurfaceStroke)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Voice action row
        Row(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleMute()
                },
                enabled = isLive,
                shape = CircleShape,
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (muted) NovaColors.Amber else NovaColors.SurfaceRaised,
                    contentColor = if (muted) NovaColors.Void else NovaColors.TextPrimary
                )
            ) {
                Icon(if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, contentDescription = "Mute")
            }

            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    if (isLive) onStopLive() else onStartLive()
                },
                shape = CircleShape,
                modifier = Modifier.size(60.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isLive) NovaColors.Rose else companion.accentColor,
                    contentColor = if (isLive) NovaColors.TextPrimary else NovaColors.Void
                )
            ) {
                Icon(
                    if (isLive) Icons.Rounded.CallEnd else Icons.Rounded.Mic,
                    contentDescription = if (isLive) "End Call" else "Start Gemini Live",
                    modifier = Modifier.size(26.dp)
                )
            }

            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onQuickMic()
                },
                shape = CircleShape,
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = NovaColors.Emerald.copy(alpha = 0.22f),
                    contentColor = NovaColors.Emerald
                )
            ) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = "Quick Mic (Offline/Hybrid)")
            }

            FilledIconButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onInterrupt()
                },
                enabled = voiceState == VoiceState.SPEAKING,
                shape = CircleShape,
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = NovaColors.SurfaceRaised,
                    contentColor = NovaColors.TextPrimary
                )
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = "Interrupt")
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Hindi, Hinglish, ya English mein likho…", fontSize = 13.sp) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = companion.accentColor,
                    unfocusedBorderColor = NovaColors.SurfaceStroke,
                    focusedTextColor = NovaColors.TextPrimary,
                    unfocusedTextColor = NovaColors.TextPrimary
                )
            )
            Spacer(modifier = Modifier.width(8.dp))
            FilledIconButton(
                onClick = {
                    if (draft.isNotBlank()) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSendPrompt(draft)
                        draft = ""
                    }
                },
                shape = CircleShape,
                modifier = Modifier.size(48.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = companion.accentColor,
                    contentColor = NovaColors.Void
                )
            ) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send")
            }
        }
    }
}
