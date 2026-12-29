package com.novaai.assistant.core

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.novaai.assistant.R

enum class VoiceState(val label: String) {
    IDLE("Ready"),
    CONNECTING("Connecting…"),
    LISTENING("Listening"),
    THINKING("Thinking"),
    SPEAKING("Speaking"),
    ERROR("Needs Attention")
}

data class CompanionPreset(
    val id: String,
    val name: String,
    val subtitle: String,
    val accentHex: Long,
    val secondaryHex: Long,
    @DrawableRes val drawableRes: Int,
    val defaultVoice: String
) {
    val accentColor: Color get() = Color(accentHex)
    val secondaryColor: Color get() = Color(secondaryHex)

    companion object {
        val ALL = listOf(
            CompanionPreset(
                id = "nova",
                name = "Nova",
                subtitle = "Sapphire Gyro Core • Hindi & English",
                accentHex = 0xFF22D3EE,
                secondaryHex = 0xFF6366F1,
                drawableRes = R.drawable.orb_nova,
                defaultVoice = "Fola"
            ),
            CompanionPreset(
                id = "helios",
                name = "Helios",
                subtitle = "Solar Amber Core • Warm Conversational",
                accentHex = 0xFFF59E0B,
                secondaryHex = 0xFFEA580C,
                drawableRes = R.drawable.orb_helios,
                defaultVoice = "Puck"
            ),
            CompanionPreset(
                id = "vega",
                name = "Vega",
                subtitle = "Emerald Hex Core • Fast Task Pilot",
                accentHex = 0xFF10B981,
                secondaryHex = 0xFF06B6D4,
                drawableRes = R.drawable.orb_vega,
                defaultVoice = "Kore"
            )
        )

        fun byId(id: String): CompanionPreset = ALL.firstOrNull { it.id == id } ?: ALL.first()
    }
}

data class TranscriptMessage(
    val id: Long = System.nanoTime(),
    val role: String, // "user" | "model" | "system"
    val text: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class MemoryFact(
    val id: Long,
    val key: String,
    val value: String,
    val updatedAtMs: Long
)

data class ScreenNodeInfo(
    val number: Int,
    val label: String,
    val className: String,
    val clickable: Boolean,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val viewId: String = ""
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

data class PendingSafetyAction(
    val token: String,
    val actionTitle: String,
    val targetLabel: String,
    val reason: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val execute: () -> Unit
)
