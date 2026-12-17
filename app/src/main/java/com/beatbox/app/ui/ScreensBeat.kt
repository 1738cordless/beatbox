package com.beatbox.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.Hit
import com.beatbox.app.model.ROWS
import com.beatbox.app.model.STEPS

private val ROW_LABEL_WIDTH = 78.dp
private val GROUP_GAP = 6.dp
private val CELL_GAP = 2.dp

/**
 * BEAT: 8 rows x 16 steps in four beat groups. Label column on the left,
 * amber hit cells brightened by velocity, white cursor outline, a thin amber
 * playhead rail on the playing column and a brief white flash on new hits.
 */
@Composable
fun BeatScreen(state: UiState, playhead: Int) {
    val labels = labelsFor(state)
    val rows = state.project.rows
    val pattern = state.activePattern
    val cursor = state.cursor
    val gridFocus = cursor.focus == Focus.GRID

    Column(Modifier.fillMaxSize()) {
        // Beat ruler: group numbers 1-4 sit above the four 4-step groups.
        Row(
            Modifier.fillMaxWidth().height(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(ROW_LABEL_WIDTH + GROUP_GAP))
            Row(Modifier.weight(1f).fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(GROUP_GAP)) {
                for (beat in 0 until 4) {
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                        Text(
                            (beat + 1).toString(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            lineHeight = 8.sp,
                            fontWeight = FontWeight.Bold,
                            color = Palette.TextFaint,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))

        Row(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.width(ROW_LABEL_WIDTH).fillMaxHeight()) {
                for (r in 0 until ROWS) {
                    RowLabel(
                        label = labels.getOrNull(r) ?: "",
                        focused = gridFocus && cursor.row == r,
                        muted = rows.getOrNull(r)?.mute ?: false,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.width(GROUP_GAP))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                for (r in 0 until ROWS) {
                    val muted = rows.getOrNull(r)?.mute ?: false
                    val line = pattern.hits.getOrNull(r)
                    Row(
                        Modifier.weight(1f).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(GROUP_GAP),
                    ) {
                        for (beat in 0 until 4) {
                            Row(
                                Modifier.weight(1f).fillMaxHeight(),
                                horizontalArrangement = Arrangement.spacedBy(CELL_GAP),
                            ) {
                                for (i in 0 until 4) {
                                    val step = beat * 4 + i
                                    val cellIndex = r * STEPS + step
                                    BeatCell(
                                        hit = line?.getOrNull(step),
                                        selected = gridFocus && cursor.row == r && cursor.step == step,
                                        playing = playhead == step,
                                        muted = muted,
                                        flashActive = state.flashCell == cellIndex,
                                        flashKey = state.flashTick,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowLabel(label: String, focused: Boolean, muted: Boolean, modifier: Modifier = Modifier) {
    Row(modifier.padding(end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(3.dp)
                .fillMaxHeight()
                .padding(vertical = 2.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(if (focused) Palette.Accent else Color.Transparent)
        )
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(
                label,
                fontSize = 10.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                color = when {
                    muted -> Palette.TextFaint
                    focused -> Palette.TextPrimary
                    else -> Palette.TextMuted
                },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            if (muted) {
                Text(
                    "MUTED",
                    fontSize = 7.sp,
                    lineHeight = 7.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = Palette.Danger,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun BeatCell(
    hit: Hit?,
    selected: Boolean,
    playing: Boolean,
    muted: Boolean,
    flashActive: Boolean,
    flashKey: Int,
    modifier: Modifier = Modifier,
) {
    val flash = remember { Animatable(0f) }
    LaunchedEffect(flashActive, flashKey) {
        if (flashActive) {
            flash.snapTo(0.32f)
            flash.animateTo(0f, tween(durationMillis = 220, easing = LinearEasing))
        } else if (flash.value != 0f) {
            flash.snapTo(0f)
        }
    }
    val shape = RoundedCornerShape(3.dp)
    val fill = when {
        hit != null -> hitColor(hit.velocity).copy(alpha = if (muted) 0.26f else 1f)
        muted -> Palette.Panel.copy(alpha = 0.55f)
        else -> Palette.Panel
    }
    val borderColor = when {
        selected -> Palette.TextPrimary
        hit == null -> Palette.Line
        else -> Color.Transparent
    }
    Box(
        modifier
            .padding(vertical = 1.5.dp)
            .clip(shape)
            .background(fill)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
    ) {
        if (playing) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Palette.AccentBright)
            )
        }
        if (hit != null && hit.semis != 0) {
            // Per-hit pitch offset is shown right on the cell so transposed hits are visible.
            Text(
                signedText(hit.semis),
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 2.dp, bottom = 0.dp),
                fontFamily = FontFamily.Monospace,
                fontSize = 7.sp,
                lineHeight = 8.sp,
                fontWeight = FontWeight.Bold,
                color = if (muted) Palette.TextMuted else Palette.Bg,
                maxLines = 1,
                softWrap = false,
            )
        }
        if (flash.value > 0.01f) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(Palette.PureWhite.copy(alpha = flash.value))
            )
        }
    }
}
