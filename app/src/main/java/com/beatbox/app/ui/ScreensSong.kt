package com.beatbox.app.ui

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.PATTERN_SLOTS

/**
 * PLAYLIST (Song): bar timeline of placed pattern blocks, a pattern rack with
 * usage counts, and a one-line explanation of what A does on the selected bar.
 * START plays the arrangement from bar 1.
 */
@Composable
fun SongScreen(state: UiState, playhead: Int, bar: Int) {
    val total = songSlotCount(state)
    val cursor = state.songCursor.coerceIn(0, (total - 1).coerceAtLeast(0))
    val visible = SONG_SLOTS_VISIBLE
    val start = if (total <= visible) 0 else (cursor - visible / 2).coerceIn(0, total - visible)
    val end = (start + visible).coerceAtMost(total)
    val song = state.project.song
    val cursorPattern = song.getOrNull(cursor) ?: -1
    val activeLetter = patternLetter(state.patternIndex)

    Column(Modifier.fillMaxSize()) {
        // Header: title, bar count, playback mode and the pattern being edited.
        Row(
            Modifier.fillMaxWidth().height(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "PLAYLIST",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp,
                color = Palette.TextPrimary,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "$total BARS",
                fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            if (start > 0 || end < total) {
                Text(
                    "BARS ${pad2(start + 1)}–${pad2(end)} OF ${pad2(total)}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 8.5.sp,
                    color = Palette.TextFaint,
                    maxLines = 1,
                )
                Spacer(Modifier.width(10.dp))
            }
            if (state.songMode) {
                Badge("PLAYLIST PLAYBACK", Palette.Accent, Palette.AccentWash)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                "EDITING PAT $activeLetter",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                color = Palette.Accent,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(4.dp))

        // Bar timeline: the arrangement.
        Row(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            for (slot in start until end) {
                val pattern = song.getOrNull(slot) ?: -1
                SongTile(
                    slot = slot,
                    pattern = pattern,
                    selected = slot == cursor,
                    playingBar = state.songMode && state.playing && bar == slot,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        Spacer(Modifier.height(5.dp))

        // Pattern rack: which patterns exist, how often they are used, which is active.
        Text(
            "PATTERN RACK · ACTIVE ${activeLetter}",
            style = MicroStyle,
            modifier = Modifier.padding(bottom = 2.dp),
        )
        Row(
            Modifier.fillMaxWidth().height(34.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (i in 0 until PATTERN_SLOTS) {
                PatternPill(
                    letter = patternLetter(i),
                    active = i == state.patternIndex,
                    uses = song.count { it == i },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        Spacer(Modifier.height(4.dp))

        // One-line guide for the bar under the cursor.
        val guide = when {
            state.songMode && state.playing -> "PLAYING · bar ${pad2(bar.coerceAtLeast(0) + 1)} · START stops"
            cursorPattern < 0 -> "BAR ${pad2(cursor + 1)} EMPTY · A places pattern $activeLetter here"
            else -> "BAR ${pad2(cursor + 1)} = PATTERN ${patternLetter(cursorPattern)} · A selects it for editing · X clears it"
        }
        Text(
            guide,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
            color = Palette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SongTile(slot: Int, pattern: Int, selected: Boolean, playingBar: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(7.dp)
    val filled = pattern >= 0
    val bg = when {
        playingBar && filled -> mixColor(Palette.PanelRaised, Palette.Accent, 0.20f)
        playingBar -> Palette.Panel.copy(alpha = 0.9f)
        filled -> Palette.PanelRaised
        else -> Palette.Panel
    }
    val borderColor = when {
        selected -> Palette.AccentBright
        playingBar -> Palette.Accent
        filled -> Palette.LineStrong
        else -> Palette.Line.copy(alpha = 0.6f)
    }
    Box(
        modifier
            .padding(vertical = 1.dp)
            .clip(shape)
            .background(bg)
            .border(if (selected) 2.dp else 1.dp, borderColor, shape)
    ) {
        if (playingBar) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(chromeBrush())
            )
        }
        Column(
            Modifier.align(Alignment.Center).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (filled) patternLetter(pattern) else "+",
                fontFamily = FontFamily.Monospace,
                fontSize = 30.sp,
                lineHeight = 31.sp,
                fontWeight = FontWeight.Bold,
                color = when {
                    !filled -> Palette.TextFaint.copy(alpha = 0.7f)
                    selected || playingBar -> Palette.AccentBright
                    else -> Palette.Accent
                },
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "BAR ${pad2(slot + 1)}",
                fontFamily = FontFamily.Monospace,
                fontSize = 8.sp,
                color = if (selected) Palette.TextPrimary else Palette.TextFaint,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PatternPill(letter: String, active: Boolean, uses: Int, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (active) Palette.AccentWash else Palette.Panel)
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = if (active) Palette.AccentBright else Palette.Line,
                shape = shape,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            letter,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            color = when {
                active -> Palette.AccentBright
                uses > 0 -> Palette.TextPrimary
                else -> Palette.TextFaint
            },
            maxLines = 1,
        )
        Spacer(Modifier.height(1.dp))
        Text(
            if (uses > 0) "×$uses" else "—",
            fontFamily = FontFamily.Monospace,
            fontSize = 7.5.sp,
            lineHeight = 8.sp,
            fontWeight = FontWeight.Bold,
            color = if (uses > 0) Palette.Accent else Palette.TextFaint,
            maxLines = 1,
        )
    }
}
