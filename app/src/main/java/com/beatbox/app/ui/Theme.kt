@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.beatbox.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Accent colours selectable in Settings. The interface itself is strictly black
 * and white: near-black surfaces, white text, flat panels — the accent is only
 * used for selection, focus, active tabs and meters. White is the default.
 */
enum class AccentChoice(val label: String, val argb: Long) {
    WHITE("White", 0xFFFFFFFF),
    SILVER("Silver", 0xFFC4CAD2),
    AMBER("Amber", 0xFFF5A623),
    ORANGE("Orange", 0xFFFF7A3D),
    RED("Red", 0xFFFF5A52),
    PINK("Pink", 0xFFFF6FA8),
    VIOLET("Violet", 0xFFB58CFF),
    BLUE("Blue", 0xFF4DA3FF),
    CYAN("Cyan", 0xFF3FD6E8),
    GREEN("Green", 0xFF5EDB8A),
    LIME("Lime", 0xFFC6E65A);

    val color: Color get() = Color(argb)

    companion object {
        fun fromName(name: String?): AccentChoice = entries.firstOrNull { it.name == name } ?: WHITE
    }
}

/**
 * Active palette. Black and white base with the chosen accent. [apply] is called
 * with the state accent before composing the UI. All "chrome" tokens are kept
 * as aliases so the flat design reads as one consistent system: chromeBrush(),
 * selectionBrush() and chromeTextBrush() are all solid accent fills.
 */
object Palette {
    private var accentChoice: AccentChoice = AccentChoice.WHITE

    fun apply(accent: AccentChoice) {
        accentChoice = accent
    }

    val isLight: Boolean get() = false
    val Bg: Color = Color(0xFF050506)
    val Bg2: Color = Color(0xFF08080A)
    val Panel: Color = Color(0xFF0E0E11)
    val PanelRaised: Color = Color(0xFF16161A)
    val PanelHigh: Color = Color(0xFF202026)
    val Line: Color = Color(0xFF26262C)
    val LineStrong: Color = Color(0xFF3C3C44)
    val TextPrimary: Color = Color(0xFFFFFFFF)
    val TextMuted: Color = Color(0xFFA8A8B0)
    val TextFaint: Color = Color(0xFF6E6E78)
    val PureWhite: Color = Color(0xFFFFFFFF)

    val Accent: Color get() = accentChoice.color
    val AccentBright: Color get() = accentChoice.color
    val AccentDeep: Color get() = Color(0xFF4A4A54)
    val AccentInk: Color = Color(0xFF08080A)
    val AccentWash: Color get() = Color(accentChoice.argb).copy(alpha = 0.16f)

    val Danger: Color = Color(0xFFFF5A52)
    val DangerWash: Color = Color(0x2AFF5A52)
    val Ok: Color = Color(0xFF5EDB8A)
    val Scrim: Color = Color(0xE6050506)
    val GateScrim: Color = Color(0xDE050506)

    // Legacy chrome aliases — flat: accent for fills, neutral greys for edges.
    val ChromeHi: Color get() = accentChoice.color
    val ChromeMid: Color get() = accentChoice.color
    val ChromeLo: Color = Color(0xFF4A4A54)
    val ChromeDark: Color = Color(0xFF2A2A30)
    val OnChrome: Color = Color(0xFF08080A)
}

/** Flat accent fill (kept under the old name so screens stay consistent). */
fun chromeBrush(horizontal: Boolean = true): Brush = SolidColor(Palette.Accent)

/** Flat accent fill for selected rows, tabs, blocks and pills. */
fun selectionBrush(): Brush = SolidColor(Palette.Accent)

/** Softer neutral fill for banners/plates. */
fun chromeSoftBrush(horizontal: Boolean = true): Brush = SolidColor(Palette.PanelHigh)

/** Solid accent for display text (the BEATBOX wordmark). */
fun chromeTextBrush(): Brush = SolidColor(Palette.Accent)

/** Solid black background. */
fun bgBrush(): Brush = SolidColor(Palette.Bg)

/** Small uppercase section/column label. */
val LabelStyle: TextStyle
    get() = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.7.sp,
        color = Palette.TextMuted,
    )

/** Micro uppercase tag / overline label. */
val MicroStyle: TextStyle
    get() = TextStyle(
        fontSize = 8.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.5.sp,
        color = Palette.TextFaint,
    )

/** Tabular numerals for BPM, values and readouts. */
val NumberStyle: TextStyle
    get() = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.5.sp,
        color = Palette.TextPrimary,
    )

/** Monospace base used with .copy(fontSize = …) for readouts. */
val MonoStyle: TextStyle
    get() = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        color = Palette.TextPrimary,
    )

/** Accent display title (brand wordmark). */
val ChromeTitleStyle: TextStyle
    get() = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = 1.2.sp,
        brush = chromeTextBrush(),
    )

/** Screen heading — solid ink, crisp. */
val HeadingStyle: TextStyle
    get() = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.9.sp,
        color = Palette.TextPrimary,
    )

/** Overlay / panel title. */
val TitleStyle: TextStyle
    get() = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = Palette.TextPrimary,
    )

val BodyStyle: TextStyle
    get() = TextStyle(
        fontSize = 13.sp,
        lineHeight = 19.sp,
        color = Palette.TextPrimary,
    )

val HintLabelStyle: TextStyle
    get() = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = Palette.TextMuted,
    )

val KeyCapTextStyle: TextStyle
    get() = TextStyle(
        fontSize = 9.5.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = 0.3.sp,
        color = Palette.TextPrimary,
    )

@Composable
fun BeatboxTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Accent,
            background = Palette.Bg,
            surface = Palette.Panel,
            onPrimary = Palette.AccentInk,
            onBackground = Palette.TextPrimary,
            onSurface = Palette.TextPrimary,
            error = Palette.Danger,
        ),
        content = content,
    )
}
