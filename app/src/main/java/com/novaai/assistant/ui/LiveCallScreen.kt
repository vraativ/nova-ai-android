package com.novaai.assistant.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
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
    onToggleMute: () -> Unit,
    onInterrupt: () -> Unit,
    onSendPrompt: (String) -> Unit,
    onConfirmSafety: () -> Unit,
    onDismissSafety: () -> Unit
) {
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val isLive = voiceState == VoiceState.CONNECTING ||
        voiceState == VoiceState.LISTENING ||
        voiceState == VoiceState.THINKING ||
        voiceState == VoiceState.SPEAKING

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
                    onClick = onConfirmSafety,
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
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Live Voice • ${companion.name}",
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = NovaColors.TextPrimary
            )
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
        }

        Spacer(modifier = Modifier.height(6.dp))
        OrbVisualizer(
            companion = companion,
            voiceState = voiceState,
            amplitude = amplitude,
            size = 184.dp
        )
        Text(text = statusText, fontSize = 12.sp, color = NovaColors.TextSecondary)

        Spacer(modifier = Modifier.height(10.dp))

        // Rolling live captions bar
        if (liveUserCaption.isNotEmpty() || liveModelCaption.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = NovaColors.SurfaceRaised,
                border = BorderStroke(1.dp, companion.accentColor.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (liveUserCaption.isNotEmpty()) {
                        Text("You: $liveUserCaption", fontSize = 12.sp, color = NovaColors.TextPrimary)
                    }
                    if (liveModelCaption.isNotEmpty()) {
                        Text("${companion.name}: $liveModelCaption", fontSize = 13.sp, color = companion.accentColor)
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        // Conversation history list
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
                            isSystem -> NovaColors.SurfaceRaised.copy(alpha = 0.7f)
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

        Spacer(modifier = Modifier.height(10.dp))

        // Call action buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledIconButton(
                onClick = onToggleMute,
                enabled = isLive,
                shape = CircleShape,
                modifier = Modifier.size(52.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (muted) NovaColors.Amber else NovaColors.SurfaceRaised,
                    contentColor = if (muted) NovaColors.Void else NovaColors.TextPrimary
                )
            ) {
                Icon(if (muted) Icons.Rounded.MicOff else Icons.Rounded.Mic, contentDescription = "Mute")
            }

            FilledIconButton(
                onClick = { if (isLive) onStopLive() else onStartLive() },
                shape = CircleShape,
                modifier = Modifier.size(64.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = if (isLive) NovaColors.Rose else companion.accentColor,
                    contentColor = if (isLive) NovaColors.TextPrimary else NovaColors.Void
                )
            ) {
                Icon(
                    if (isLive) Icons.Rounded.CallEnd else Icons.Rounded.Mic,
                    contentDescription = if (isLive) "End Call" else "Start Call",
                    modifier = Modifier.size(28.dp)
                )
            }

            FilledIconButton(
                onClick = onInterrupt,
                enabled = voiceState == VoiceState.SPEAKING,
                shape = CircleShape,
                modifier = Modifier.size(52.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = NovaColors.SurfaceRaised,
                    contentColor = NovaColors.TextPrimary
                )
            ) {
                Icon(Icons.Rounded.Stop, contentDescription = "Barge-in / Interrupt")
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Quick text input bar (also works without API key for local testing!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("Ask Nova in Hindi, Hinglish, or English…", fontSize = 13.sp) },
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
                Icon(Icons.Rounded.Send, contentDescription = "Send")
            }
        }
    }
}
