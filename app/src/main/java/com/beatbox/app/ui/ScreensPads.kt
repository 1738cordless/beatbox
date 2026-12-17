package com.beatbox.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.ROWS

/**
 * PADS 2.2.0 — chrome hardware performance surface.
 *
 * A 2x4 pad grid (▲ ▼ ◀ ▶ · A B X Y). Bank A fires the eight tracks, bank B
 * reaches library sounds beyond the rows. Each pad is a raised chrome-trimmed
 * panel that flashes a chrome sheen on a hit, the row under the cursor keeps
 * a bright rim and a chrome plate along its bottom edge, and record-arm /
 * repeat-held show as badges in the header.
 */
@Composable
fun PadsScreen(state: UiState) {
    val bankA = state.padBank == PAD_BANK_A

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "PADS",
            tag = if (bankA) "BANK A · TRACK PADS" else "BANK B · LIBRARY SOUNDS",
            trailing = {
                if (state.recordArmed) {
                    Badge("● REC ARMED", Palette.Danger, Palette.DangerWash)
                    Spacer(Modifier.width(6.dp))
                }
                if (state.repeatHeld) {
                    Badge("REPEAT", Palette.Accent, Palette.AccentWash)
                    Spacer(Modifier.width(6.dp))
                }
                TagPill(
                    "BANK A",
                    modifier = Modifier.alpha(if (bankA) 1f else 0.5f),
                    active = bankA,
                )
                Spacer(Modifier.width(5.dp))
                TagPill(
                    "BANK B",
                    modifier = Modifier.alpha(if (!bankA) 1f else 0.5f),
                    active = !bankA,
                )
            },
        )
        Spacer(Modifier.height(4.dp))

        Column(Modifier.weight(1f).fillMaxWidth()) {
            for (row in 0 until 2) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    for (col in 0 until 4) {
                        val pad = row * 4 + col
                        PadCell(state, pad, Modifier.weight(1f).fillMaxHeight())
                    }
                }
            }
        }
    }
}

@Composable
private fun PadCell(state: UiState, pad: Int, modifier: Modifier = Modifier) {
    val target = padTarget(state, pad)
    val bankA = state.padBank == PAD_BANK_A
    val flashing = state.padFlash == pad
    val flash = remember { Animatable(0f) }
    LaunchedEffect(flashing, state.padFlashTick) {
        if (flashing) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(durationMillis = 220, easing = LinearEasing))
        } else if (flash.value != 0f) {
            flash.snapTo(0f)
        }
    }
    val f = flash.value
    val pressed = f > 0.01f
    val selected = bankA && target.rowIndex == state.cursor.row
    val empty = !bankA && target.sound == null
    val shape = RoundedCornerShape(10.dp)

    val bg = if (pressed) {
        mixColor(Palette.PanelRaised, Palette.ChromeMid, f * 0.35f)
    } else {
        Palette.PanelRaised
    }

    val borderModifier = when {
        selected -> Modifier.border(1.5.dp, Palette.AccentBright, shape)
        pressed -> Modifier.border(1.5.dp, mixColor(Palette.ChromeMid, Palette.AccentBright, f), shape)
        else -> Modifier.border(1.25.dp, chromeBrush(horizontal = false), shape)
    }

    val microLabel = when {
        bankA -> "TRACK ${target.rowIndex + 1}"
        target.sound != null -> "LIB ${ROWS + pad + 1}"
        else -> "BANK B"
    }

    val plateAlpha = when {
        selected -> 1f
        pressed -> f
        else -> 0f
    }

    Box(
        modifier
            .padding(3.dp)
            .clip(shape)
            .background(bg)
            .then(borderModifier)
    ) {
        // Chrome sheen laid over the pad face while a hit is landing.
        if (pressed) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(chromeBrush(horizontal = false))
                    .alpha((f * 0.5f).coerceIn(0f, 1f))
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                KeyCap(target.key, accent = selected, big = true)
                Spacer(Modifier.weight(1f))
                Text(
                    microLabel,
                    fontSize = 8.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    color = Palette.TextFaint,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Text(
                    if (empty) "—" else target.label,
                    modifier = Modifier.weight(1f),
                    fontSize = 19.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 0.5.sp,
                    color = if (empty) Palette.TextFaint else Palette.TextPrimary,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.width(4.dp))
                if (bankA) {
                    GlyphIcon(Glyph.BEAT, size = 12.dp, tint = Palette.TextFaint)
                } else {
                    GlyphIcon(Glyph.NOTE, size = 12.dp, tint = Palette.TextFaint)
                }
            }
        }

        // Chrome lip along the bottom edge: lit on the row under the cursor and on a hit.
        if (plateAlpha > 0.01f) {
            ChromePlate(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 18.dp)
                    .alpha(plateAlpha.coerceIn(0f, 1f)),
                height = 3.dp,
            )
        }
    }
}
