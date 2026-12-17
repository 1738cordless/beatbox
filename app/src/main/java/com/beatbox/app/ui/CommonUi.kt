package com.beatbox.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

// ===========================================================================
// CHROME KIT — shared primitives for every screen. Frozen API for v2.2.
// Everything here reads Palette live, so both finishes work automatically.
// ===========================================================================

/**
 * Rounded metal-trimmed panel: glass/steel fill with a lit chrome edge
 * (bright top, dark bottom) and optional raised surface. Use [padding] to inset
 * content (default 0 — screens add their own inner padding when needed).
 */
@Composable
fun ChromePanel(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(8.dp),
    raised: Boolean = false,
    padding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier
            .clip(shape)
            .background(if (raised) Palette.PanelRaised else Palette.Panel)
            .border(1.dp, Palette.Line, shape)
            .padding(padding),
        content = content,
    )
}

/** Thin chrome bead used as a decorative rule (full width of its parent). */
@Composable
fun ChromePlate(modifier: Modifier = Modifier, height: Dp = 3.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2))
            .background(chromeBrush())
    )
}

/** Fading hairline divider. */
@Composable
fun ChromeDivider(modifier: Modifier = Modifier, color: Color = Palette.Line) {
    Box(
        modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(color)
    )
}

/** Small metallic keycap for controller hints and pad legends. */
@Composable
fun KeyCap(key: String, modifier: Modifier = Modifier, accent: Boolean = false, big: Boolean = false) {
    val shape = RoundedCornerShape(5.dp)
    val base = modifier.clip(shape).then(
        if (accent) {
            Modifier.background(selectionBrush(), shape)
        } else {
            Modifier.background(Palette.PanelHigh, shape)
        }
    )
    Box(
        base
            .border(1.dp, if (accent) Palette.ChromeLo else Palette.LineStrong, shape)
            .padding(horizontal = if (big) 7.dp else 5.dp, vertical = if (big) 2.dp else 1.dp),
    ) {
        Text(
            key,
            style = KeyCapTextStyle.copy(
                fontSize = if (big) 12.5.sp else 9.5.sp,
                color = if (accent) Palette.OnChrome else Palette.TextPrimary,
                letterSpacing = if (big) 0.4.sp else 0.2.sp,
            ),
            maxLines = 1,
        )
    }
}

/** Tiny uppercase status tag (MUTE, SOLO, ON TRACK, IMPORTED, …). */
@Composable
fun Badge(text: String, color: Color, background: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .padding(horizontal = 5.dp, vertical = 1.5.dp),
    ) {
        Text(
            text,
            fontSize = 8.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.4.sp,
            color = color,
            maxLines = 1,
        )
    }
}

/** Compact readout chip: tiny label over a value. Used sparingly for inspector readouts. */
@Composable
fun InfoChip(label: String, value: String, modifier: Modifier = Modifier, highlighted: Boolean = false) {
    val shape = RoundedCornerShape(5.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (highlighted) Palette.AccentWash else Palette.PanelHigh)
            .border(1.dp, if (highlighted) Palette.Accent else Palette.Line, shape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            label,
            fontSize = 7.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.5.sp,
            color = if (highlighted) Palette.Accent else Palette.TextFaint,
            maxLines = 1,
        )
        Text(
            value,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Palette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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

/** Wall of metal fill for parameter bars, meter levels and progress. */
@Composable
fun ChromeMeterBar(fraction: Float, modifier: Modifier = Modifier, height: Dp = 8.dp, track: Color = Palette.PanelHigh) {
    val shape = RoundedCornerShape(height / 2)
    Box(modifier.height(height).clip(shape).background(track)) {
        val f = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
        if (f > 0f) {
            Box(Modifier.fillMaxWidth(f).fillMaxHeight().background(chromeBrush()))
        }
    }
}

/** Section label with a small chrome dash to its left. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, color: Color = Palette.TextMuted) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(9.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(Palette.AccentDeep)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text,
            fontSize = 9.5.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            color = color,
            maxLines = 1,
        )
    }
}

/** Small outlined tag pill (pattern letters, bar numbers, counts). */
@Composable
fun TagPill(text: String, modifier: Modifier = Modifier, active: Boolean = false, accent: Boolean = false) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .clip(shape)
            .background(
                when {
                    accent -> Palette.Accent
                    active -> Palette.AccentWash
                    else -> Palette.PanelHigh
                }
            )
            .border(1.dp, if (active || accent) Palette.Accent else Palette.Line, shape)
            .padding(horizontal = 7.dp, vertical = 2.dp),
    ) {
        Text(
            text,
            fontSize = 9.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.4.sp,
            color = when {
                accent -> Palette.AccentInk
                active -> Palette.TextPrimary
                else -> Palette.TextMuted
            },
            maxLines = 1,
        )
    }
}

/**
 * Screen header: small chrome bar, crisp solid heading, optional quiet tag, and
 * trailing composables. Deliberately plain — gradient type is reserved for the
 * BEATBOX wordmark so working screens stay calm and readable.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    tag: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth().height(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(13.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(chromeBrush(horizontal = false))
        )
        Spacer(Modifier.width(7.dp))
        Text(title, style = HeadingStyle, maxLines = 1)
        if (tag != null) {
            Spacer(Modifier.width(9.dp))
            Text(
                tag,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.5.sp,
                color = Palette.TextFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.weight(1f))
        trailing()
    }
}

// ---------------------------------------------------------------------------
// Vector glyphs drawn on Canvas (no icon font dependency, crisp on any DPI).
// ---------------------------------------------------------------------------

enum class Glyph { BEAT, PADS, SOUND, ROLL, PLAYLIST, MIXER, KIT, SETTINGS, PLAY, STOP, MENU, BACK, NOTE, LOCK }

@Composable
fun GlyphIcon(glyph: Glyph, modifier: Modifier = Modifier, size: Dp = 18.dp, tint: Color = Palette.TextPrimary) {
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        when (glyph) {
            Glyph.BEAT -> {
                // 4x4 step grid; the first cell is lit.
                for (r in 0 until 4) {
                    for (c in 0 until 4) {
                        val lit = (r == 0 && c == 0) || (r == 2 && c == 2) || (r == 3 && c == 1)
                        drawRoundRect(
                            color = if (lit) tint else tint.copy(alpha = 0.35f),
                            topLeft = Offset(c * w / 4f + w * 0.04f, r * h / 4f + h * 0.04f),
                            size = Size(w / 4f - w * 0.08f, h / 4f - h * 0.08f),
                            cornerRadius = CornerRadius(w * 0.03f, w * 0.03f),
                        )
                    }
                }
            }
            Glyph.PADS -> {
                val gap = w * 0.08f
                val cell = w / 2f - gap * 1.5f
                for (r in 0 until 2) for (c in 0 until 2) {
                    val lit = r == 0 && c == 0
                    drawRoundRect(
                        color = if (lit) tint else tint.copy(alpha = 0.4f),
                        topLeft = Offset(gap + c * (cell + gap), gap + r * (cell + gap)),
                        size = Size(cell, cell),
                        cornerRadius = CornerRadius(w * 0.12f, w * 0.12f),
                    )
                }
            }
            Glyph.SOUND -> {
                // Three faders.
                for (i in 0 until 3) {
                    val x = w * (0.2f + i * 0.3f)
                    drawLine(tint.copy(alpha = 0.5f), Offset(x, h * 0.12f), Offset(x, h * 0.88f), strokeWidth = w * 0.07f, cap = StrokeCap.Round)
                    val ky = h * (0.35f + (i * 0.2f) % 0.5f)
                    drawRoundRect(tint, Offset(x - w * 0.12f, ky - h * 0.07f), Size(w * 0.24f, h * 0.14f), CornerRadius(w * 0.05f, w * 0.05f))
                }
            }
            Glyph.ROLL -> {
                // Three white-key bars with a black-key pair, plus a note dot.
                val kw = w * 0.2f
                for (i in 0 until 4) {
                    drawRoundRect(
                        color = tint.copy(alpha = if (i == 1) 0.95f else 0.55f),
                        topLeft = Offset(w * 0.08f + i * kw, h * 0.12f),
                        size = Size(kw * 0.82f, h * 0.76f),
                        cornerRadius = CornerRadius(w * 0.04f, w * 0.04f),
                    )
                }
                for (i in 0 until 3) {
                    if (i == 1) continue
                    drawRoundRect(
                        color = tint.copy(alpha = 0.9f),
                        topLeft = Offset(w * 0.08f + i * kw + kw * 0.55f, h * 0.12f),
                        size = Size(kw * 0.5f, h * 0.44f),
                        cornerRadius = CornerRadius(w * 0.02f, w * 0.02f),
                    )
                }
            }
            Glyph.PLAYLIST -> {
                // Timeline blocks on two lanes.
                val rows = listOf(
                    floatArrayOf(0.08f, 0.46f) to floatArrayOf(0.10f, 0.78f) to floatArrayOf(0.30f, 0.72f),
                    floatArrayOf(0.08f, 0.52f) to floatArrayOf(0.10f, 0.70f) to floatArrayOf(0.30f, 0.80f),
                )
                drawRoundRect(tint, Offset(w * 0.08f, h * 0.16f), Size(w * 0.36f, h * 0.26f), CornerRadius(w * 0.05f, w * 0.05f))
                drawRoundRect(tint.copy(alpha = 0.55f), Offset(w * 0.54f, h * 0.16f), Size(w * 0.38f, h * 0.26f), CornerRadius(w * 0.05f, w * 0.05f))
                drawRoundRect(tint.copy(alpha = 0.55f), Offset(w * 0.08f, h * 0.56f), Size(w * 0.52f, h * 0.26f), CornerRadius(w * 0.05f, w * 0.05f))
                drawRoundRect(tint, Offset(w * 0.66f, h * 0.56f), Size(w * 0.26f, h * 0.26f), CornerRadius(w * 0.05f, w * 0.05f))
                // keep compiler happy about unused dummy
                if (rows.isEmpty()) drawCircle(tint, 0f)
            }
            Glyph.MIXER -> {
                // Three vertical faders.
                for (i in 0 until 3) {
                    val x = w * (0.2f + i * 0.3f)
                    drawLine(tint.copy(alpha = 0.45f), Offset(x, h * 0.12f), Offset(x, h * 0.88f), strokeWidth = w * 0.06f, cap = StrokeCap.Round)
                    val ky = h * (0.62f - i * 0.16f)
                    drawRoundRect(tint, Offset(x - w * 0.13f, ky - h * 0.06f), Size(w * 0.26f, h * 0.12f), CornerRadius(w * 0.04f, w * 0.04f))
                }
            }
            Glyph.KIT -> {
                // Drum shell with lugs and a rim highlight.
                drawCircle(tint.copy(alpha = 0.35f), radius = w * 0.4f, center = Offset(w * 0.5f, h * 0.5f))
                drawCircle(tint, radius = w * 0.4f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(width = w * 0.1f))
                drawCircle(tint, radius = w * 0.1f, center = Offset(w * 0.5f, h * 0.5f))
                drawLine(tint, Offset(w * 0.13f, h * 0.5f), Offset(w * 0.87f, h * 0.5f), strokeWidth = w * 0.05f, cap = StrokeCap.Round)
            }
            Glyph.SETTINGS -> {
                // Gear: eight teeth around a ring with a centre dot.
                val cx = w / 2f
                val cy = h / 2f
                val r = w * 0.28f
                for (i in 0 until 8) {
                    val a = i * Math.PI.toFloat() / 4f
                    val x1 = cx + kotlin.math.cos(a) * r * 1.05f
                    val y1 = cy + kotlin.math.sin(a) * r * 1.05f
                    val x2 = cx + kotlin.math.cos(a) * r * 1.62f
                    val y2 = cy + kotlin.math.sin(a) * r * 1.62f
                    drawLine(tint, Offset(x1, y1), Offset(x2, y2), strokeWidth = w * 0.13f, cap = StrokeCap.Round)
                }
                drawCircle(tint, radius = r * 1.05f, center = Offset(cx, cy), style = Stroke(width = w * 0.1f))
                drawCircle(tint, radius = r * 0.34f, center = Offset(cx, cy))
            }
            Glyph.PLAY -> {
                val p = Path().apply {
                    moveTo(w * 0.26f, h * 0.16f)
                    lineTo(w * 0.86f, h * 0.5f)
                    lineTo(w * 0.26f, h * 0.84f)
                    close()
                }
                drawPath(p, tint)
            }
            Glyph.STOP -> {
                drawRoundRect(tint, Offset(w * 0.22f, h * 0.22f), Size(w * 0.56f, h * 0.56f), CornerRadius(w * 0.08f, w * 0.08f))
            }
            Glyph.MENU -> {
                for (i in 0 until 3) {
                    drawLine(tint, Offset(w * 0.14f, h * (0.26f + i * 0.24f)), Offset(w * 0.86f, h * (0.26f + i * 0.24f)), strokeWidth = h * 0.11f, cap = StrokeCap.Round)
                }
            }
            Glyph.BACK -> {
                val p = Path().apply {
                    moveTo(w * 0.56f, h * 0.16f)
                    lineTo(w * 0.2f, h * 0.5f)
                    lineTo(w * 0.56f, h * 0.84f)
                }
                drawPath(p, tint, style = Stroke(width = w * 0.14f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawLine(tint, Offset(w * 0.26f, h * 0.5f), Offset(w * 0.86f, h * 0.5f), strokeWidth = w * 0.14f, cap = StrokeCap.Round)
            }
            Glyph.NOTE -> {
                drawOval(tint, Offset(w * 0.14f, h * 0.56f), Size(w * 0.42f, h * 0.32f))
                drawLine(tint, Offset(w * 0.52f, h * 0.70f), Offset(w * 0.52f, h * 0.12f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.52f, h * 0.14f), Offset(w * 0.84f, h * 0.24f), strokeWidth = w * 0.1f, cap = StrokeCap.Round)
            }
            Glyph.LOCK -> {
                drawRoundRect(tint.copy(alpha = 0.6f), Offset(w * 0.2f, h * 0.46f), Size(w * 0.6f, h * 0.42f), CornerRadius(w * 0.08f, w * 0.08f))
                drawArc(tint, 180f, 180f, false, Offset(w * 0.3f, h * 0.14f), Size(w * 0.4f, h * 0.62f), style = Stroke(width = w * 0.1f, cap = StrokeCap.Round))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Formatters shared by every screen
// ---------------------------------------------------------------------------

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

/** Hit fill by velocity on the Beat grid: flat, from dim accent to full accent. */
fun hitColor(velocity: Float): Color {
    val v = if (velocity.isFinite()) velocity.coerceIn(0.1f, 1.5f) else 1f
    val t = if (v <= 1f) 0.45f + (v - 0.1f) / 0.9f * 0.55f else 1f
    return mixColor(Palette.PanelHigh, Palette.Accent, t.coerceIn(0f, 1f))
}

/** Rectangle path helper for drawScope consumers. */
@Suppress("unused")
fun DrawScope.roundRectFill(color: Color, x: Float, y: Float, w: Float, h: Float, radius: Float) {
    drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(radius, radius))
}
