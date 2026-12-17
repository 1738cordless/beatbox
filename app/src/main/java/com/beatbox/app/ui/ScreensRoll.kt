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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.BASS_ROW
import com.beatbox.app.model.Projects
import com.beatbox.app.model.STEPS
import kotlin.math.roundToInt

private val PIANO_GUTTER_WIDTH = 46.dp

/**
 * PIANO: 808 roll. A 9-row pitch window around the cursor (top = highest)
 * against 16 step columns grouped by four. Notes are amber blocks spanning
 * their length; slide notes are outlined with a leading chevron. The cursor
 * cell gets a white outline and the playing step a rail on the top edge.
 */
@Composable
fun PianoScreen(state: UiState, playhead: Int) {
    val pc = state.pianoCursor
    // pianoWindowTop() returns the lowest pitch of the 9-row window; rows cover
    // [low, low + PIANO_VISIBLE_ROWS - 1] and the highest pitch sits at the top.
    val topSemis = pianoWindowTop(pc.semis) + (PIANO_VISIBLE_ROWS - 1)
    val pattern = state.activePattern
    val current = Projects.noteAt(pattern, pc.step)

    val instrument = labelsFor(state).getOrElse(BASS_ROW) { "808" }
    val noteText = if (current == null) {
        "STEP ${pad2(pc.step + 1)} · NO NOTE · KEY ${signedText(pc.semis)} ${semitoneName(pc.semis)}"
    } else {
        val vel = (current.velocity * 100f).roundToInt()
        val slide = if (current.slide) " · SLIDE" else ""
        "STEP ${pad2(current.startStep + 1)} · ${signedText(current.semis)} st ${semitoneName(current.semis)} · LEN ${current.lengthSteps} · VEL $vel%$slide"
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "808 ROLL · $instrument",
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
                color = Palette.Accent,
                maxLines = 1,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "TYPE ${patternLetter(state.patternIndex)} · ROW ${BASS_ROW + 1}",
                fontFamily = FontFamily.Monospace,
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                color = Palette.TextFaint,
                maxLines = 1,
            )
            Spacer(Modifier.width(10.dp))
            Text(
                noteText,
                modifier = Modifier.weight(1f),
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium,
                color = Palette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "STEP ${pad2(pc.step + 1)}/16",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(3.dp))

        Row(Modifier.weight(1f).fillMaxWidth()) {
            // Semitone gutter: signed value + note name, root row accented.
            Column(Modifier.width(PIANO_GUTTER_WIDTH).fillMaxHeight().padding(end = 4.dp)) {
                for (row in 0 until PIANO_VISIBLE_ROWS) {
                    val semis = topSemis - row
                    val root = semis == 0
                    Row(
                        Modifier.weight(1f).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            signedText(semis),
                            modifier = Modifier.width(21.dp),
                            textAlign = TextAlign.End,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            fontWeight = if (root) FontWeight.Bold else FontWeight.Medium,
                            color = if (root) Palette.Accent else Palette.TextMuted,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            semitoneName(semis),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 8.sp,
                            color = if (root) Palette.Accent.copy(alpha = 0.75f) else Palette.TextFaint,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }

            val rollShape = RoundedCornerShape(5.dp)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(rollShape)
                    .background(Palette.Panel)
                    .border(1.dp, Palette.Line, rollShape)
            ) {
                Canvas(Modifier.matchParentSize()) {
                    val rows = PIANO_VISIBLE_ROWS
                    val rowH = size.height / rows
                    val colW = size.width / STEPS
                    val hair = 1.dp.toPx()

                    // Row bands: root row gets a faint amber wash, others alternate subtly.
                    for (row in 0 until rows) {
                        val semis = topSemis - row
                        val y = row * rowH
                        if (semis == 0) {
                            drawRect(Palette.Accent.copy(alpha = 0.10f), Offset(0f, y), Size(size.width, rowH))
                        } else if (row % 2 == 0) {
                            drawRect(Palette.PureWhite.copy(alpha = 0.022f), Offset(0f, y), Size(size.width, rowH))
                        }
                    }

                    // Horizontal row separators.
                    for (row in 1 until rows) {
                        val y = row * rowH
                        drawLine(Palette.Line, Offset(0f, y), Offset(size.width, y), strokeWidth = hair)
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

                    // Playing step: soft column tint and a rail on the top edge.
                    if (playhead in 0 until STEPS) {
                        val x = playhead * colW
                        drawRect(Palette.AccentBright.copy(alpha = 0.08f), Offset(x, 0f), Size(colW, size.height))
                        drawRect(Palette.AccentBright, Offset(x, 0f), Size(colW, 2.5.dp.toPx()))
                    }

                    // Notes as amber blocks spanning lengthSteps.
                    val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    val inset = 1.5.dp.toPx()
                    for (note in pattern.notes) {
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
                                color = Palette.Accent.copy(alpha = 0.30f * alpha),
                                topLeft = Offset(x, y),
                                size = Size(w, h),
                                cornerRadius = radius,
                            )
                            drawRoundRect(
                                color = Palette.Accent,
                                topLeft = Offset(x, y),
                                size = Size(w, h),
                                cornerRadius = radius,
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                            // Leading chevron marks a slide note.
                            val cx = x + 5.dp.toPx()
                            val cy = y + h / 2f
                            val arm = (h * 0.20f).coerceAtLeast(1.5.dp.toPx())
                            val reach = 2.5.dp.toPx()
                            drawLine(Palette.AccentBright, Offset(cx + reach, cy - arm), Offset(cx, cy), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                            drawLine(Palette.AccentBright, Offset(cx, cy), Offset(cx + reach, cy + arm), strokeWidth = 1.6.dp.toPx(), cap = StrokeCap.Round)
                        } else {
                            drawRoundRect(
                                color = Palette.Accent.copy(alpha = alpha),
                                topLeft = Offset(x, y),
                                size = Size(w, h),
                                cornerRadius = radius,
                            )
                        }
                    }

                    // Cursor cell: white outline.
                    val cursorRow = topSemis - pc.semis
                    if (cursorRow in 0 until rows) {
                        val x = pc.step.coerceIn(0, STEPS - 1) * colW + inset
                        val y = cursorRow * rowH + inset
                        val w = (colW - inset * 2f).coerceAtLeast(2f)
                        val h = (rowH - inset * 2f).coerceAtLeast(2f)
                        drawRoundRect(
                            color = Palette.TextPrimary,
                            topLeft = Offset(x, y),
                            size = Size(w, h),
                            cornerRadius = radius,
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                }
            }
        }
    }
}
