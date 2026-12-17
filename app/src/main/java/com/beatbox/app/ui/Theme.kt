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

/** The two hardware finishes Beatbox ships with: black anodised and brushed white. */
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
    val onChrome: Color,
)

private val BlackChrome = PaletteSpec(
    light = false,
    bg = Color(0xFF060708),
    panel = Color(0xFF0E1013),
    panelRaised = Color(0xFF15181C),
    panelHigh = Color(0xFF20252C),
    line = Color(0xFF242A32),
    lineStrong = Color(0xFF4A535E),
    textPrimary = Color(0xFFF3F5F7),
    textMuted = Color(0xFFA0A8B3),
    textFaint = Color(0xFF646C78),
    accent = Color(0xFFE4E9EF),
    accentBright = Color(0xFFFFFFFF),
    accentDeep = Color(0xFF7A838F),
    accentInk = Color(0xFF08090B),
    accentWash = Color(0x26FFFFFF),
    danger = Color(0xFFFF5F57),
    dangerWash = Color(0x26FF5F57),
    ok = Color(0xFF7BD88F),
    pureWhite = Color(0xFFFFFFFF),
    scrim = Color(0xD9060708),
    gateScrim = Color(0xC2060708),
    chromeHi = Color(0xFFF9FAFC),
    chromeMid = Color(0xFFB7BFC9),
    chromeLo = Color(0xFF69727E),
    onChrome = Color(0xFF08090B),
)

private val WhiteChrome = PaletteSpec(
    light = true,
    bg = Color(0xFFE9ECEF),
    panel = Color(0xFFFFFFFF),
    panelRaised = Color(0xFFF7F8FA),
    panelHigh = Color(0xFFE2E6EB),
    line = Color(0xFFD0D6DD),
    lineStrong = Color(0xFF9AA4B0),
    textPrimary = Color(0xFF0C0E11),
    textMuted = Color(0xFF4A535E),
    textFaint = Color(0xFF8791A0),
    accent = Color(0xFF2F353D),
    accentBright = Color(0xFF0A0C0F),
    accentDeep = Color(0xFF9BA5B2),
    accentInk = Color(0xFFFFFFFF),
    accentWash = Color(0x1A2F353D),
    danger = Color(0xFFC0392F),
    dangerWash = Color(0x1FC0392F),
    ok = Color(0xFF2E7D46),
    pureWhite = Color(0xFFFFFFFF),
    scrim = Color(0xA6E6E9ED),
    gateScrim = Color(0xCCE9ECEF),
    chromeHi = Color(0xFFFFFFFF),
    chromeMid = Color(0xFFD3D9E0),
    chromeLo = Color(0xFF98A2AE),
    onChrome = Color(0xFF0C0E11),
)

/**
 * Active theme palette. Call [apply] with the state theme before composing the
 * UI; every colour is then read live from the selected finish (Black Chrome or
 * White Chrome). Monochrome by design — state is carried by contrast, border
 * weight and the metallic chrome gradient so it survives a grayscale display.
 */
object Palette {
    private var spec: PaletteSpec = BlackChrome

    fun apply(theme: AppTheme) {
        spec = if (theme == AppTheme.WHITE_CHROME) WhiteChrome else BlackChrome
    }

    val isLight: Boolean get() = spec.light
    val Bg: Color get() = spec.bg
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
    val OnChrome: Color get() = spec.onChrome
}

/** Brushed-metal gradient used for active rails, keycaps and panel edges. */
fun chromeBrush(horizontal: Boolean = true): Brush =
    if (horizontal) {
        Brush.horizontalGradient(listOf(Palette.ChromeHi, Palette.ChromeMid, Palette.ChromeLo, Palette.ChromeMid))
    } else {
        Brush.verticalGradient(listOf(Palette.ChromeHi, Palette.ChromeMid, Palette.ChromeLo))
    }

/** Small uppercase section/column label. */
val LabelStyle: TextStyle
    get() = TextStyle(
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.2.sp,
        color = Palette.TextMuted,
    )

/** Micro uppercase tag / overline label. */
val MicroStyle: TextStyle
    get() = TextStyle(
        fontSize = 8.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.1.sp,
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

/** Overlay / panel title. */
val TitleStyle: TextStyle
    get() = TextStyle(
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.4.sp,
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
        fontSize = 10.5.sp,
        fontWeight = FontWeight.Medium,
        color = Palette.TextMuted,
    )

val KeyCapTextStyle: TextStyle
    get() = TextStyle(
        fontSize = 9.5.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.3.sp,
        color = Palette.TextPrimary,
    )

@Composable
fun BeatboxTheme(content: @Composable () -> Unit) {
    // Screens paint every colour explicitly from Palette, so the Material scheme
    // only needs neutral defaults for the few Material components we use.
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
