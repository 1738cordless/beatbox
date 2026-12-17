package com.beatbox.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object Palette {
    val Graphite = Color(0xFF0E1012)
    val Panel = Color(0xFF16191D)
    val PanelRaised = Color(0xFF1C2025)
    val PanelHigh = Color(0xFF252A31)
    val Line = Color(0xFF272C33)
    val LineStrong = Color(0xFF3B424C)
    val TextPrimary = Color(0xFFECEEF0)
    val TextMuted = Color(0xFF8C949D)
    val TextFaint = Color(0xFF5E6670)
    val Amber = Color(0xFFF2A33A)
    val AmberBright = Color(0xFFFFC46B)
    val AmberDeep = Color(0xFF8A5A1F)
    val AmberInk = Color(0xFF1A1206)
    val Danger = Color(0xFFE5645C)
    val Ok = Color(0xFF7CC48A)
}

val LabelStyle = TextStyle(
    fontSize = 10.sp,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 1.2.sp,
    color = Palette.TextMuted,
)

val NumberStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontSize = 13.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.5.sp,
    color = Palette.TextPrimary,
)

val TitleStyle = TextStyle(
    fontSize = 17.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 1.6.sp,
    color = Palette.TextPrimary,
)

val BodyStyle = TextStyle(
    fontSize = 13.sp,
    lineHeight = 19.sp,
    color = Palette.TextPrimary,
)

val HintLabelStyle = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.Medium,
    color = Palette.TextMuted,
)

val KeyCapTextStyle = TextStyle(
    fontSize = 9.5.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.3.sp,
    color = Palette.TextPrimary,
)

@Composable
fun BeatboxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Amber,
            background = Palette.Graphite,
            surface = Palette.Panel,
            onPrimary = Palette.AmberInk,
            onBackground = Palette.TextPrimary,
            onSurface = Palette.TextPrimary,
        ),
        content = content,
    )
}
