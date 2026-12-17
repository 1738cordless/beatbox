@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.beatbox.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** The two metal finishes Beatbox ships with. */
enum class AppTheme(val label: String) {
    BLACK_CHROME("Black Chrome"),
    WHITE_CHROME("White Chrome");

    companion object {
        fun fromName(name: String?): AppTheme = entries.firstOrNull { it.name == name } ?: BLACK_CHROME
    }
}

private data class PaletteSpec(
    val light: Boolean,
    val bg: Color,
    val bg2: Color,
    val panel: Color,
    val panelRaised: Color,
    val panelHigh: Color,
    val line: Color,
    val lineStrong: Color,
    val textPrimary: Color,
    val textMuted: Color,
    val textFaint: Color,
    val accent: Color,
    val accentBright: Color,
    val accentDeep: Color,
    val accentInk: Color,
    val accentWash: Color,
    val danger: Color,
    val dangerWash: Color,
    val ok: Color,
    val pureWhite: Color,
    val scrim: Color,
    val gateScrim: Color,
    val chromeHi: Color,
    val chromeMid: Color,
    val chromeLo: Color,
    val chromeDark: Color,
    val onChrome: Color,
)

private val BlackChrome = PaletteSpec(
    light = false,
    bg = Color(0xFF050607),
    bg2 = Color(0xFF0C0E12),
    panel = Color(0xFF0C0E12),
    panelRaised = Color(0xFF15191E),
    panelHigh = Color(0xFF1E242C),
    line = Color(0xFF232A33),
    lineStrong = Color(0xFF3E4957),
    textPrimary = Color(0xFFF4F6F9),
    textMuted = Color(0xFFA8B1BD),
    textFaint = Color(0xFF6B7480),
    accent = Color(0xFFE9EEF4),
    accentBright = Color(0xFFFFFFFF),
    accentDeep = Color(0xFF7F8996),
    accentInk = Color(0xFF07090B),
    accentWash = Color(0x24FFFFFF),
    danger = Color(0xFFFF5A52),
    dangerWash = Color(0x2AFF5A52),
    ok = Color(0xFF7BD88F),
    pureWhite = Color(0xFFFFFFFF),
    scrim = Color(0xE0040506),
    gateScrim = Color(0xD9050607),
    chromeHi = Color(0xFFE8EDF2),
    chromeMid = Color(0xFFA2ADB9),
    chromeLo = Color(0xFF4D5764),
    chromeDark = Color(0xFF1F252C),
    onChrome = Color(0xFF07090B),
)

private val WhiteChrome = PaletteSpec(
    light = true,
    bg = Color(0xFFE4E8EC),
    bg2 = Color(0xFFF4F6F8),
    panel = Color(0xFFF7F8FA),
    panelRaised = Color(0xFFFFFFFF),
    panelHigh = Color(0xFFE2E6EB),
    line = Color(0xFFCFD5DC),
    lineStrong = Color(0xFF97A1AD),
    textPrimary = Color(0xFF0A0C0F),
    textMuted = Color(0xFF48515C),
    textFaint = Color(0xFF808A97),
    accent = Color(0xFF20252B),
    accentBright = Color(0xFF000000),
    accentDeep = Color(0xFF8D97A4),
    accentInk = Color(0xFFFFFFFF),
    accentWash = Color(0x1A20252B),
    danger = Color(0xFFC0392F),
    dangerWash = Color(0x1FC0392F),
    ok = Color(0xFF2E7D46),
    pureWhite = Color(0xFFFFFFFF),
    scrim = Color(0xB8E4E7EB),
    gateScrim = Color(0xD9EAEDF0),
    chromeHi = Color(0xFFFFFFFF),
    chromeMid = Color(0xFFCFD6DE),
    chromeLo = Color(0xFF8C96A3),
    chromeDark = Color(0xFF59626E),
    onChrome = Color(0xFF0A0C0F),
)

/**
 * Active theme palette. [apply] is called with the state theme before composing
 * the UI. The look is machined metal: near-black glass panels with mirror-chrome
 * trim and highlights (Black Chrome) or a brushed silver finish (White Chrome).
 * Touches of chrome are carried by real multi-stop gradients, not flat grey.
 */
object Palette {
    private var spec: PaletteSpec = BlackChrome

    fun apply(theme: AppTheme) {
        spec = if (theme == AppTheme.WHITE_CHROME) WhiteChrome else BlackChrome
    }

    val isLight: Boolean get() = spec.light
    val Bg: Color get() = spec.bg
    val Bg2: Color get() = spec.bg2
    val Panel: Color get() = spec.panel
    val PanelRaised: Color get() = spec.panelRaised
    val PanelHigh: Color get() = spec.panelHigh
    val Line: Color get() = spec.line
    val LineStrong: Color get() = spec.lineStrong
    val TextPrimary: Color get() = spec.textPrimary
    val TextMuted: Color get() = spec.textMuted
    val TextFaint: Color get() = spec.textFaint
    val Accent: Color get() = spec.accent
    val AccentBright: Color get() = spec.accentBright
    val AccentDeep: Color get() = spec.accentDeep
    val AccentInk: Color get() = spec.accentInk
    val AccentWash: Color get() = spec.accentWash
    val Danger: Color get() = spec.danger
    val DangerWash: Color get() = spec.dangerWash
    val Ok: Color get() = spec.ok
    val PureWhite: Color get() = spec.pureWhite
    val Scrim: Color get() = spec.scrim
    val GateScrim: Color get() = spec.gateScrim
    val ChromeHi: Color get() = spec.chromeHi
    val ChromeMid: Color get() = spec.chromeMid
    val ChromeLo: Color get() = spec.chromeLo
    val ChromeDark: Color get() = spec.chromeDark
    val OnChrome: Color get() = spec.onChrome
}

/**
 * Mirror-chrome gradient with soft specular bands — reserved for hardware accents
 * (wordmark, rails, plates, keycaps, active fills, hits, bars). Satin surfaces
 * like selected rows and tabs use [selectionBrush] instead so the finish reads
 * as machined metal, not a glossy sticker.
 */
fun chromeBrush(horizontal: Boolean = true): Brush {
    val stops = arrayOf(
        0.00f to Palette.ChromeHi,
        0.18f to Palette.ChromeMid,
        0.42f to Palette.ChromeLo,
        0.52f to Palette.ChromeMid,
        0.74f to Palette.ChromeLo,
        1.00f to Palette.ChromeDark,
    )
    return if (horizontal) Brush.horizontalGradient(*stops) else Brush.verticalGradient(*stops)
}

/** Satin brushed-steel fill for selected rows, tabs, blocks and pills. */
fun selectionBrush(): Brush = Brush.verticalGradient(
    0f to Palette.ChromeHi,
    0.5f to Palette.ChromeMid,
    1f to Palette.ChromeLo,
)

/** Softer brushed-metal fill for large surfaces (header plates, banners). */
fun chromeSoftBrush(horizontal: Boolean = true): Brush {
    val stops = arrayOf(
        0.00f to Palette.ChromeHi.copy(alpha = 0.95f),
        0.35f to Palette.ChromeMid.copy(alpha = 0.88f),
        1.00f to Palette.ChromeLo.copy(alpha = 0.92f),
    )
    return if (horizontal) Brush.horizontalGradient(*stops) else Brush.verticalGradient(*stops)
}

/** Vertical metal sheen for big display text. Dark ink gradient in White Chrome so titles stay legible. */
fun chromeTextBrush(): Brush =
    if (Palette.isLight) {
        Brush.verticalGradient(
            0f to Color(0xFF14181D),
            0.55f to Palette.ChromeDark,
            1f to Palette.ChromeLo,
        )
    } else {
        Brush.verticalGradient(
            0f to Palette.ChromeHi,
            0.45f to Palette.ChromeMid,
            1f to Palette.ChromeLo,
        )
    }

/** App background: dark glass with a faint top-down sheen. */
fun bgBrush(): Brush = Brush.verticalGradient(0f to Palette.Bg2, 0.55f to Palette.Bg, 1f to Palette.Bg)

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

/** Chrome-gradient display title (brand wordmark). */
val ChromeTitleStyle: TextStyle
    get() = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontSize = 13.sp,
        fontWeight = FontWeight.Black,
        letterSpacing = 1.2.sp,
        brush = chromeTextBrush(),
    )

/** Screen heading — solid ink, crisp, no gradient. */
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
    val light = Palette.isLight
    MaterialTheme(
        colorScheme = if (light) {
            lightColorScheme(
                primary = Palette.Accent,
                background = Palette.Bg,
                surface = Palette.Panel,
                onPrimary = Palette.AccentInk,
                onBackground = Palette.TextPrimary,
                onSurface = Palette.TextPrimary,
                error = Palette.Danger,
            )
        } else {
            darkColorScheme(
                primary = Palette.Accent,
                background = Palette.Bg,
                surface = Palette.Panel,
                onPrimary = Palette.AccentInk,
                onBackground = Palette.TextPrimary,
                onSurface = Palette.TextPrimary,
                error = Palette.Danger,
            )
        },
        content = content,
    )
}
