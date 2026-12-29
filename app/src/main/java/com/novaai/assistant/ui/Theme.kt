package com.novaai.assistant.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object NovaColors {
    val Void = Color(0xFF05070D)
    val Surface = Color(0xFF0C1220)
    val SurfaceRaised = Color(0xFF131C30)
    val SurfaceStroke = Color(0xFF22304D)
    val TextPrimary = Color(0xFFF3F7FF)
    val TextSecondary = Color(0xFF94A3B8)
    val Cyan = Color(0xFF22D3EE)
    val Indigo = Color(0xFF6366F1)
    val Violet = Color(0xFFA78BFA)
    val Emerald = Color(0xFF10B981)
    val Amber = Color(0xFFF59E0B)
    val Rose = Color(0xFFF43F5E)
}

private val NovaDarkColorScheme = darkColorScheme(
    primary = NovaColors.Cyan,
    onPrimary = NovaColors.Void,
    secondary = NovaColors.Indigo,
    onSecondary = NovaColors.TextPrimary,
    tertiary = NovaColors.Violet,
    background = NovaColors.Void,
    onBackground = NovaColors.TextPrimary,
    surface = NovaColors.Surface,
    onSurface = NovaColors.TextPrimary,
    surfaceVariant = NovaColors.SurfaceRaised,
    onSurfaceVariant = NovaColors.TextSecondary,
    outline = NovaColors.SurfaceStroke,
    error = NovaColors.Rose
)

private val NovaTypography = Typography(
    headlineLarge = TextStyle(
        fontSize = 30.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.5).sp,
        color = NovaColors.TextPrimary
    ),
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        color = NovaColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = NovaColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = NovaColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.4.sp,
        color = NovaColors.TextPrimary
    )
)

@Composable
fun NovaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NovaDarkColorScheme,
        typography = NovaTypography,
        content = content
    )
}
