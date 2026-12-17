package com.beatbox.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Shared primitives: keycaps, tags, bars and small value formatters.
// ---------------------------------------------------------------------------

/** Outlined keycap used for controller hints and pad key legends. */
@Composable
fun KeyCap(key: String, modifier: Modifier = Modifier, accent: Boolean = false, big: Boolean = false) {
    val shape = RoundedCornerShape(3.dp)
    val base = modifier.clip(shape).then(
        if (accent) Modifier.background(chromeBrush(), shape) else Modifier.background(Palette.PanelHigh, shape)
    )
    Box(
        base
            .border(1.dp, if (accent) Palette.ChromeLo else Palette.LineStrong, shape)
            .padding(horizontal = if (big) 6.dp else 5.dp, vertical = if (big) 2.dp else 1.dp),
    ) {
        Text(
            key,
            style = KeyCapTextStyle.copy(
                fontSize = if (big) 12.sp else 9.5.sp,
                color = if (accent) Palette.OnChrome else Palette.TextPrimary,
            ),
            maxLines = 1,
        )
    }
}

/** Tiny uppercase status tag (IN USE, CORE, IMPORTED, MUTE, SOLO, …). */
@Composable
fun Badge(text: String, color: Color, background: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(3.dp))
            .background(background)
            .padding(horizontal = 3.dp, vertical = 1.dp),
    ) {
        Text(
            text,
            fontSize = 7.5.sp,
            lineHeight = 8.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
            color = color,
            maxLines = 1,
        )
    }
}

/** Horizontal fill/meter bar with a clamped 0..1 fraction. */
@Composable
fun MeterBar(fraction: Float, color: Color, track: Color, modifier: Modifier = Modifier, height: Dp = 5.dp) {
    val shape = RoundedCornerShape(height / 2)
    Box(modifier.height(height).clip(shape).background(track)) {
        val f = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
        if (f > 0f) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(color))
        }
    }
}

fun pad2(value: Int): String = value.toString().padStart(2, '0')

/** Signed value for pitch / semitone readouts: 0, +1, -12. */
fun signedText(value: Int): String = if (value > 0) "+$value" else value.toString()

/** Pan readout: "C", "L 35%", "R 20%". */
fun panText(pan: Float): String {
    if (!pan.isFinite() || pan == 0f) return "C"
    val pct = (abs(pan) * 100f).roundToInt().coerceIn(0, 100)
    return if (pan < 0f) "L $pct%" else "R $pct%"
}

fun mixColor(a: Color, b: Color, t: Float): Color {
    val k = if (t.isFinite()) t.coerceIn(0f, 1f) else 0f
    return Color(
        red = a.red + (b.red - a.red) * k,
        green = a.green + (b.green - a.green) * k,
        blue = a.blue + (b.blue - a.blue) * k,
        alpha = a.alpha + (b.alpha - a.alpha) * k,
    )
}

/** Hit brightness by velocity: quiet hits sit deep amber, loud hits reach bright amber. */
fun hitColor(velocity: Float): Color {
    val v = if (velocity.isFinite()) velocity.coerceIn(0.1f, 1.5f) else 1f
    return if (v <= 1f) {
        mixColor(Palette.AccentDeep, Palette.Accent, (v - 0.1f) / 0.9f)
    } else {
        mixColor(Palette.Accent, Palette.AccentBright, (v - 1f) / 0.5f)
    }
}
