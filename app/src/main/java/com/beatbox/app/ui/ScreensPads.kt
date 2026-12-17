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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.ROWS

/**
 * PADS: 2x4 performance pads. Bank A triggers the eight rows, bank B reaches
 * library sounds beyond the rows. Hits flash amber, repeat-held keeps a warm
 * outline on every pad, and record-arm shows a red badge.
 */
@Composable
fun PadsScreen(state: UiState) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BankTab("BANK A", active = state.padBank == PAD_BANK_A)
            Spacer(Modifier.width(5.dp))
            BankTab("BANK B", active = state.padBank == PAD_BANK_B)
            Spacer(Modifier.weight(1f))
            if (state.repeatHeld) {
                Badge("REPEAT", Palette.Accent, Palette.AccentWash)
                Spacer(Modifier.width(6.dp))
            }
            if (state.recordArmed) {
                Badge("● REC ARMED", Palette.Danger, Palette.DangerWash)
            }
        }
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
private fun BankTab(label: String, active: Boolean) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier
            .height(20.dp)
            .clip(shape)
            .background(if (active) Palette.AccentWash else Color.Transparent)
            .border(1.dp, if (active) Palette.Accent else Palette.Line, shape)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = if (active) Palette.Accent else Palette.TextMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun PadCell(state: UiState, pad: Int, modifier: Modifier = Modifier) {
    val target = padTarget(state, pad)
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
    val selected = state.padBank == PAD_BANK_A && target.rowIndex == state.cursor.row
    val empty = target.sound == null && state.padBank == PAD_BANK_B
    val shape = RoundedCornerShape(7.dp)
    val bg = when {
        f > 0.01f -> mixColor(Palette.PanelRaised, Palette.Accent, f * 0.5f)
        selected -> Palette.PanelRaised
        else -> Palette.Panel
    }
    val borderColor = when {
        f > 0.01f -> Palette.AccentBright
        selected -> Palette.Accent
        state.repeatHeld -> Palette.Accent.copy(alpha = 0.55f)
        else -> Palette.Line
    }
    val borderWidth = if (f > 0.01f || selected) 1.5.dp else 1.dp
    val subLabel = when {
        target.rowIndex >= 0 -> "ROW ${target.rowIndex + 1}"
        target.sound != null -> "LIB ${ROWS + pad + 1}"
        else -> "—"
    }
    Box(
        modifier
            .padding(3.dp)
            .clip(shape)
            .background(bg)
            .border(borderWidth, borderColor, shape)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                KeyCap(target.key, big = true)
                Spacer(Modifier.weight(1f))
                Text(
                    subLabel,
                    fontSize = 8.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    color = Palette.TextFaint,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                target.label,
                fontSize = 21.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp,
                color = if (empty) Palette.TextFaint else Palette.TextPrimary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
