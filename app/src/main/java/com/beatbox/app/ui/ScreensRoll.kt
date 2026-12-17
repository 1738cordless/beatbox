package com.beatbox.app.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.Projects
import com.beatbox.app.model.ROWS
import com.beatbox.app.model.STEPS
import kotlin.math.roundToInt

private val ROLL_GUTTER_WIDTH = 52.dp

/**
 * PIANO ROLL: chrome per-track roll. Edits only the selected track (state.rollRow):
 * a 9-row pitch window around the cursor (top = highest) against 16 step columns
 * grouped by four. Notes of the active track are chrome blocks spanning their
 * length; slide notes are outlined with a leading chevron. The cursor cell gets a
 * white outline with a soft outer glow and the playing step a top rail.
 */
@Composable
fun PianoScreen(state: UiState, playhead: Int) {
    val pc = state.pianoCursor
    val rollRow = state.rollRow.coerceIn(0, ROWS - 1)
    // pianoWindowTop() returns the lowest pitch of the 9-row window; rows cover
    // [low, low + PIANO_VISIBLE_ROWS - 1] and the highest pitch sits at the top.
    val topSemis = pianoWindowTop(pc.semis) + (PIANO_VISIBLE_ROWS - 1)
    val pattern = state.activePattern
    val current = Projects.noteAt(pattern, pc.step, rollRow)
    val rowNotes = Projects.notesForRow(pattern, rollRow)

    val instrument = labelsFor(state).getOrElse(rollRow) { "TRACK" }
    val noteChip = if (current == null) {
        "EMPTY · A ADDS A NOTE"
    } else {
        val vel = if (current.velocity.isFinite()) (current.velocity * 100f).roundToInt() else 100
        val slide = if (current.slide) " · SLIDE" else ""
        "${signedText(current.semis)} st ${semitoneName(current.semis)} · LEN ${current.lengthSteps} · VEL $vel%$slide"
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "PIANO ROLL",
            tag = "808 ROLL · $instrument · TRACK ${rollRow + 1} OF 8 · TYPE ${patternLetter(state.patternIndex)}",
        ) {
            Text(
                "STEP ${pad2(pc.step + 1)}/16",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                color = Palette.TextMuted,
                maxLines = 1,
                softWrap = false,
            )
        }
        Spacer(Modifier.height(3.dp))

        Row(
            Modifier.fillMaxWidth().heightIn(min = 22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InfoChip("TRACK", "${rollRow + 1} · $instrument")
            Spacer(Modifier.width(6.dp))
            InfoChip("KEY", "${signedText(pc.semis)} st ${semitoneName(pc.semis)}")
            Spacer(Modifier.width(6.dp))
            InfoChip("NOTE", noteChip, highlighted = current != null)
            Spacer(Modifier.weight(1f))
            TagPill("L2+▲▼ TRACK")
        }
        Spacer(Modifier.height(3.dp))

        Row(Modifier.weight(1f).fillMaxWidth()) {
            // Pitch gutter: 9 rows aligned with the roll lanes, root row on chrome.
            Column(Modifier.width(ROLL_GUTTER_WIDTH).fillMaxHeight().padding(end = 4.dp)) {
                for (row in 0 until PIANO_VISIBLE_ROWS) {
                    val semis = topSemis - row
                    val root = semis == 0
                    val onCursorPitch = semis == pc.semis
                    val label = "${signedText(semis)}  ${semitoneName(semis)}"
                    Box(
                        Modifier.weight(1f).fillMaxWidth().padding(vertical = 1.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (root) {
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(chromeBrush()),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    label,
                                    modifier = Modifier.padding(horizontal = 4.dp),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Black,
                                    color = Palette.OnChrome,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        } else {
                            Text(
                                label,
                                modifier = Modifier.padding(horizontal = 4.dp),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 8.5.sp,
                                fontWeight = if (onCursorPitch) FontWeight.Bold else FontWeight.Medium,
                                color = if (onCursorPitch) Palette.TextMuted else Palette.TextFaint,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }

            val rollShape = RoundedCornerShape(6.dp)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(rollShape)
                    .background(Palette.Panel)
                    .border(1.25.dp, chromeBrush(horizontal = false), rollShape)
            ) {
                Canvas(Modifier.matchParentSize()) {
                    val rows = PIANO_VISIBLE_ROWS
                    val rowH = size.height / rows
                    val colW = size.width / STEPS
                    val hair = 1.dp.toPx()

                    // Lane bands: black-key rows slightly darker, root row a faint accent wash.
                    for (row in 0 until rows) {
                        val semis = topSemis - row
                        val mod = ((semis % 12) + 12) % 12
                        val blackKey = mod == 1 || mod == 3 || mod == 6 || mod == 8 || mod == 10
                        val y = row * rowH
                        if (blackKey) {
                            drawRect(
                                color = Palette.PanelHigh.copy(alpha = 0.35f),
                                topLeft = Offset(0f, y),
                                size = Size(size.width, rowH),
                            )
                        }
                        if (semis == 0) {
                            drawRect(
                                color = Palette.Accent.copy(alpha = 0.08f),
                                topLeft = Offset(0f, y),
                                size = Size(size.width, rowH),
                            )
                        }
                    }

                    // Horizontal lane separators.
                    for (row in 1 until rows) {
                        val y = row * rowH
                        drawLine(Palette.Line, Offset(0f, y), Offset(size.width, y), strokeWidth = hair)
                    }

                    // Playing column: soft tint under the grid lines.
                    if (playhead in 0 until STEPS) {
                        val x = playhead * colW
                        drawRect(
                            color = Palette.AccentBright.copy(alpha = 0.08f),
                            topLeft = Offset(x, 0f),
                            size = Size(colW, size.height),
                        )
                    }

                    // Step columns; every beat (4 steps) is stronger.
                    for (step in 0..STEPS) {
                        val x = (step * colW).coerceIn(0f, size.width)
                        val strong = step % 4 == 0
                        drawLine(
                            color = if (strong) Palette.LineStrong else Palette.Line.copy(alpha = 0.55f),
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = if (strong) 1.5.dp.toPx() else hair,
                        )
                    }

                    // Playing column rail on the top edge.
                    if (playhead in 0 until STEPS) {
                        val x = playhead * colW
                        drawRect(Palette.AccentBright, Offset(x, 0f), Size(colW, 2.5.dp.toPx()))
                    }

                    // Chrome gradient for note blocks (allocated once per frame).
                    val noteBrush = Brush.verticalGradient(
                        0f to Palette.Accent,
                        0.55f to mixColor(Palette.Accent, Palette.AccentDeep, 0.5f),
                        1f to Palette.AccentDeep,
                    )
                    val inset = 1.5.dp.toPx()
                    val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    val chevron = Path()

                    // Notes of the selected track only.
                    for (note in rowNotes) {
                        val row = topSemis - note.semis
                        if (row < 0 || row >= rows) continue
                        val startStep = note.startStep.coerceIn(0, STEPS - 1)
                        val len = note.lengthSteps.coerceIn(1, STEPS - startStep)
                        val x = startStep * colW + inset
                        val w = (len * colW - inset * 2f).coerceAtLeast(3.dp.toPx())
                        val padY = rowH * 0.14f
                        val y = row * rowH + padY
                        val h = (rowH - padY * 2f).coerceAtLeast(2.dp.toPx())
                        val v = if (note.velocity.isFinite()) note.velocity.coerceIn(0.1f, 1.5f) else 1f
                        val t = ((v - 0.1f) / 1.4f).coerceIn(0f, 1f)
                        val alpha = 0.55f + 0.45f * t

                        if (note.slide) {
                            drawRoundRect(
                                brush = noteBrush,
                                topLeft = Offset(x, y),
                                size = Size(w, h),
                                cornerRadius = radius,
                                alpha = alpha * 0.55f,
                            )
                            drawRoundRect(
                                color = Palette.AccentBright,
                                topLeft = Offset(x, y),
                                size = Size(w, h),
                                cornerRadius = radius,
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                            // Leading triangle chevron marks a slide note.
                            val triH = (h * 0.42f).coerceAtLeast(3.dp.toPx())
                            val triW = (triH * 0.72f).coerceAtMost((w * 0.40f).coerceAtLeast(2.dp.toPx()))
                            val tx = x + 3.dp.toPx()
                            val ty = y + (h - triH) / 2f
                            chevron.reset()
                            chevron.moveTo(tx, ty)
                            chevron.lineTo(tx + triW, ty + triH / 2f)
                            chevron.lineTo(tx, ty + triH)
                            chevron.close()
                            drawPath(chevron, Palette.AccentInk)
                        } else {
                            drawRoundRect(
                                brush = noteBrush,
                                topLeft = Offset(x, y),
                                size = Size(w, h),
                                cornerRadius = radius,
                                alpha = alpha,
                            )
                        }
                    }

                    // Cursor cell: outline with a soft outer glow.
                    val cursorRow = topSemis - pc.semis
                    if (cursorRow in 0 until rows) {
                        val step = pc.step.coerceIn(0, STEPS - 1)
                        val x = step * colW + inset
                        val y = cursorRow * rowH + inset
                        val w = (colW - inset * 2f).coerceAtLeast(2f)
                        val h = (rowH - inset * 2f).coerceAtLeast(2f)
                        val glowPad = 1.25.dp.toPx()
                        drawRoundRect(
                            color = Palette.AccentBright.copy(alpha = 0.25f),
                            topLeft = Offset(x - glowPad, y - glowPad),
                            size = Size(w + glowPad * 2f, h + glowPad * 2f),
                            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            style = Stroke(width = 1.dp.toPx()),
                        )
                        drawRoundRect(
                            color = Palette.AccentBright,
                            topLeft = Offset(x, y),
                            size = Size(w, h),
                            cornerRadius = radius,
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        Box(
            Modifier.fillMaxWidth().height(12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Text(
                "A ADD/REMOVE · HOLD A + ◀▶ LENGTH · HOLD A + ▲▼ VELOCITY · X SLIDE · Y CLEAR · L2 + ▲▼ TRACK",
                fontSize = 8.sp,
                color = Palette.TextFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
