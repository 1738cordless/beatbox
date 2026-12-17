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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.PATTERN_SLOTS

/**
 * SONG: bar timeline of pattern slots plus a compact A..H pattern strip.
 * Eight slots are visible at a time, windowed around the song cursor.
 */
@Composable
fun SongScreen(state: UiState, playhead: Int, bar: Int) {
    val total = songSlotCount(state)
    val cursor = state.songCursor.coerceIn(0, (total - 1).coerceAtLeast(0))
    val visible = SONG_SLOTS_VISIBLE
    val start = if (total <= visible) 0 else (cursor - visible / 2).coerceIn(0, total - visible)
    val end = (start + visible).coerceAtMost(total)
    val song = state.project.song

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "SONG",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.8.sp,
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
            Text(
                "CURSOR BAR ${pad2(cursor + 1)}",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                fontWeight = FontWeight.Medium,
                color = Palette.TextMuted,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(4.dp))

        // Bar timeline.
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

        // Pattern slots A..H with in-song indicators and the active pattern highlighted.
        Row(
            Modifier.fillMaxWidth().height(28.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (i in 0 until PATTERN_SLOTS) {
                PatternPill(
                    letter = patternLetter(i),
                    active = i == state.patternIndex,
                    used = song.contains(i),
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun SongTile(slot: Int, pattern: Int, selected: Boolean, playingBar: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    val filled = pattern >= 0
    val bg = when {
        playingBar && filled -> mixColor(Palette.PanelRaised, Palette.Amber, 0.22f)
        playingBar -> Palette.Panel.copy(alpha = 0.9f)
        filled -> Palette.PanelRaised
        else -> Palette.Panel
    }
    val borderColor = when {
        selected -> Palette.TextPrimary
        playingBar -> Palette.Amber
        filled -> Palette.Line
        else -> Palette.Line.copy(alpha = 0.6f)
    }
    val borderWidth = if (selected) 2.dp else 1.dp
    Box(
        modifier
            .padding(vertical = 1.dp)
            .clip(shape)
            .background(bg)
            .border(borderWidth, borderColor, shape)
    ) {
        if (playingBar) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Palette.AmberBright)
            )
        }
        Column(
            Modifier.align(Alignment.Center).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (filled) patternLetter(pattern) else "·",
                fontFamily = FontFamily.Monospace,
                fontSize = 26.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                color = when {
                    !filled -> Palette.TextFaint
                    playingBar -> Palette.AmberBright
                    else -> Palette.Amber
                },
                maxLines = 1,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                pad2(slot + 1),
                fontFamily = FontFamily.Monospace,
                fontSize = 8.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PatternPill(letter: String, active: Boolean, used: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier
            .clip(shape)
            .background(if (active) Palette.AmberWash else Palette.Panel)
            .border(
                width = if (active) 1.5.dp else 1.dp,
                color = if (active) Palette.Amber else Palette.Line,
                shape = shape,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            letter,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            color = when {
                active -> Palette.AmberBright
                used -> Palette.TextPrimary
                else -> Palette.TextFaint
            },
            maxLines = 1,
        )
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .width(5.dp)
                .height(5.dp)
                .clip(CircleShape)
                .background(if (used) Palette.Amber else Color.Transparent)
        )
    }
}
