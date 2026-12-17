package com.beatbox.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.Hit
import com.beatbox.app.model.Projects
import com.beatbox.app.model.ROWS
import com.beatbox.app.model.STEPS
import kotlin.math.roundToInt

private val TRACK_WIDTH = 96.dp
private val COLUMN_GAP = 5.dp
private val GROUP_GAP = 5.dp
private val CELL_GAP = 2.dp

/**
 * BEAT GRID (v2.2): chrome hardware step sequencer. Header with cursor readout
 * (or EDITING chip for tempo/swing), a 1–4 beat ruler, 8 chrome track plates on
 * the left, a 4×4-grouped grid of 16 steps (velocity-shaded metal hits, pitch
 * markers, playhead rail, white cursor outline, hit flash) and an inspector
 * footer with the selected hit's data and pattern totals.
 */
@Composable
fun BeatScreen(state: UiState, playhead: Int) {
    val labels = labelsFor(state)
    val rows = state.project.rows
    val pattern = state.activePattern
    val cursor = state.cursor
    val gridFocus = cursor.focus == Focus.GRID

    val cursorHit = pattern.hits.getOrNull(cursor.row)?.getOrNull(cursor.step)
    val hitCount = Projects.hitCount(pattern)
    val noteCount = pattern.notes.size

    Column(Modifier.fillMaxSize()) {
        // ---------------- 1) Header row (24dp) ----------------
        ScreenHeader(
            title = "BEAT GRID",
            tag = "PATTERN ${patternLetter(state.patternIndex)}",
        ) {
            when (cursor.focus) {
                Focus.TEMPO -> InfoChip(
                    label = "EDITING",
                    value = "BPM ${state.project.bpm.roundToInt()} · ▲▼ CHANGE · ◀▶ SWING",
                    highlighted = true,
                )
                Focus.SWING -> InfoChip(
                    label = "EDITING",
                    value = "SWING ${state.project.swing.roundToInt()}% · ▲▼ CHANGE · ◀▶ BPM",
                    highlighted = true,
                )
                Focus.GRID -> {}
            }
        }
        Spacer(Modifier.height(2.dp))

        // ---------------- 2) Beat ruler (14dp) ----------------
        Row(
            Modifier.fillMaxWidth().height(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(Modifier.width(TRACK_WIDTH + COLUMN_GAP))
            Row(
                Modifier.weight(1f).fillMaxHeight(),
                horizontalArrangement = Arrangement.spacedBy(GROUP_GAP),
            ) {
                for (beat in 0 until 4) {
                    Row(
                        Modifier.weight(1f).fillMaxHeight(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .width(2.dp)
                                .height(7.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(chromeBrush())
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            (beat + 1).toString(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.5.sp,
                            lineHeight = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = Palette.TextFaint,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(2.dp))

        // ---------------- 3) Main area ----------------
        Row(Modifier.weight(1f).fillMaxWidth()) {
            // Left: 8 track plates
            Column(Modifier.width(TRACK_WIDTH).fillMaxHeight()) {
                for (r in 0 until ROWS) {
                    TrackPlate(
                        index = r,
                        label = labels.getOrNull(r) ?: "",
                        active = gridFocus && cursor.row == r,
                        muted = rows.getOrNull(r)?.mute ?: false,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.width(COLUMN_GAP))

            // Right: 8 rows x 4 beat groups x 4 cells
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
                                        selected = cursor.row == r && cursor.step == step,
                                        dimCursor = !gridFocus,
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
        Spacer(Modifier.height(3.dp))

        // ---------------- 5) Inspector footer (24dp) ----------------
        Row(
            Modifier.fillMaxWidth().height(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val hitText = if (cursorHit != null) {
                val pct = (cursorHit.velocity * 100f).roundToInt()
                "VEL ${pct}% · KEY ${signedText(cursorHit.semis)} st ${semitoneName(cursorHit.semis)}"
            } else {
                "EMPTY · A ADDS A HIT"
            }
            val trackLabel = labels.getOrNull(cursor.row) ?: ""
            Text(
                "TRACK ${cursor.row + 1} · $trackLabel",
                fontSize = 10.5.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Palette.TextPrimary,
                maxLines = 1,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                "STEP ${pad2(cursor.step + 1)}",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                color = Palette.TextMuted,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Text(
                hitText,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                fontWeight = if (cursorHit != null) FontWeight.Bold else FontWeight.Normal,
                color = if (cursorHit != null) Palette.TextPrimary else Palette.TextFaint,
                maxLines = 1,
            )
            Spacer(Modifier.width(14.dp))
            Text(
                "$hitCount HITS · $noteCount NOTES",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                lineHeight = 12.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun TrackPlate(
    index: Int,
    label: String,
    active: Boolean,
    muted: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(5.dp)
    Box(modifier.padding(vertical = 1.5.dp)) {
        Row(
            Modifier
                .fillMaxSize()
                .then(if (active) Modifier.shadow(2.dp, shape, clip = false) else Modifier)
                .clip(shape)
                .then(
                    if (active) Modifier.background(selectionBrush())
                    else Modifier.background(Palette.Panel.copy(alpha = 0.7f))
                )
                .border(
                    width = if (active) 1.25.dp else 1.dp,
                    color = if (active) Palette.AccentBright else Palette.Line,
                    shape = shape,
                )
                .padding(horizontal = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                (index + 1).toString(),
                fontFamily = FontFamily.Monospace,
                fontSize = 8.5.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Bold,
                color = when {
                    active -> Palette.OnChrome.copy(alpha = 0.7f)
                    else -> Palette.TextFaint
                },
                maxLines = 1,
            )
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                modifier = Modifier.weight(1f),
                fontSize = 11.5.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.2.sp,
                color = when {
                    muted && active -> Palette.OnChrome.copy(alpha = 0.45f)
                    muted -> Palette.TextFaint
                    active -> Palette.OnChrome
                    else -> Palette.TextMuted
                },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            if (muted) {
                Badge(
                    text = "MUTE",
                    color = Palette.Danger,
                    background = Palette.DangerWash,
                    modifier = Modifier.padding(start = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun BeatCell(
    hit: Hit?,
    selected: Boolean,
    dimCursor: Boolean,
    playing: Boolean,
    muted: Boolean,
    flashActive: Boolean,
    flashKey: Int,
    modifier: Modifier = Modifier,
) {
    val flash = remember { Animatable(0f) }
    LaunchedEffect(flashActive, flashKey) {
        if (flashActive) {
            flash.snapTo(0.45f)
            flash.animateTo(0f, tween(durationMillis = 240, easing = LinearEasing))
        } else if (flash.value != 0f) {
            flash.snapTo(0f)
        }
    }
    val shape = RoundedCornerShape(4.dp)

    Box(modifier.padding(vertical = 1.5.dp)) {
        // Cell body: clipped fill + gloss + pitch marker + flash
        Box(
            Modifier
                .matchParentSize()
                .clip(shape)
                .background(
                    when {
                        hit != null -> hitColor(hit.velocity).copy(alpha = if (muted) 0.3f else 1f)
                        muted -> Palette.Panel.copy(alpha = 0.45f)
                        else -> Palette.Panel
                    }
                )
                .then(if (hit == null) Modifier.border(1.dp, Palette.Line, shape) else Modifier)
        ) {
            if (hit != null) {
                // Glossy metal highlight across the top half of the hit block.
                Canvas(Modifier.matchParentSize()) {
                    val g = if (muted) 0.18f else 0.55f
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(Palette.PureWhite.copy(alpha = g), Color.Transparent),
                            startY = 0f,
                            endY = size.height * 0.55f,
                        )
                    )
                }
                if (hit.semis != 0) {
                    Text(
                        signedText(hit.semis),
                        modifier = Modifier.align(Alignment.BottomEnd).padding(end = 2.5.dp, bottom = 0.5.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 7.5.sp,
                        lineHeight = 8.sp,
                        fontWeight = FontWeight.Black,
                        color = if (muted) Palette.TextMuted else Palette.OnChrome,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            if (flash.value > 0.01f) {
                Box(
                    Modifier
                        .matchParentSize()
                        .background(Palette.PureWhite.copy(alpha = flash.value))
                )
            }
        }

        // Playhead: subtle column tint + chrome rail along the top edge.
        if (playing) {
            Box(
                Modifier
                    .matchParentSize()
                    .clip(shape)
                    .background(Palette.AccentWash.copy(alpha = 0.06f))
            )
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(1.25.dp))
                    .background(chromeBrush())
            )
        }

        // Cursor: soft outer glow + crisp AccentBright outline. Dimmed when grid not focused.
        if (selected) {
            Canvas(Modifier.matchParentSize()) {
                val r = 4.dp.toPx()
                val a = if (dimCursor) 0.45f else 1f
                drawRoundRect(
                    color = Palette.Accent.copy(alpha = 0.25f * a),
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(r + 2.dp.toPx(), r + 2.dp.toPx()),
                    style = Stroke(width = 5.dp.toPx()),
                )
                val inset = 1.25.dp.toPx()
                drawRoundRect(
                    color = Palette.AccentBright.copy(alpha = a),
                    topLeft = Offset(inset, inset),
                    size = Size(size.width - inset * 2f, size.height - inset * 2f),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }
    }
}
