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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.PATTERN_SLOTS

/** Bars shown per page of the playlist timeline: 2 rows of 8. */
private const val BARS_PER_PAGE = 16

/**
 * PLAYLIST (Song), v2.2 chrome finish: header with bar count and playback mode,
 * a two-row (2 × 8) bar timeline page with placed pattern blocks, a pattern rack
 * with usage counts, and a one-line guide for the selected bar. START plays the
 * arrangement from bar 1.
 */
@Composable
fun SongScreen(state: UiState, playhead: Int, bar: Int) {
    val total = songSlotCount(state)
    val cursor = state.songCursor.coerceIn(0, (total - 1).coerceAtLeast(0))
    val page = cursor / BARS_PER_PAGE
    val start = page * BARS_PER_PAGE
    val endSlot = minOf(start + BARS_PER_PAGE - 1, total - 1)
    val song = state.project.song
    val cursorPattern = song.getOrNull(cursor) ?: -1
    val activeLetter = patternLetter(state.patternIndex)
    val playingList = state.songMode && state.playing
    val playingBar = bar.coerceAtLeast(0)

    Column(Modifier.fillMaxSize()) {
        // ---------------- 1) Header (24dp) ----------------
        ScreenHeader(
            title = "PLAYLIST",
            tag = "$total BARS · EDITING PATTERN $activeLetter",
        ) {
            if (playingList) {
                Badge("PLAYLIST PLAYBACK", Palette.AccentInk, Palette.Accent)
                Spacer(Modifier.width(6.dp))
                Text(
                    "BAR ${pad2(playingBar + 1)}",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Palette.TextPrimary,
                    maxLines = 1,
                )
            } else {
                TagPill(
                    if (state.songMode) "PLAYLIST MODE" else "PATTERN LOOP",
                    active = state.songMode,
                )
            }
        }
        Spacer(Modifier.height(5.dp))

        // ---------------- 2) Timeline: 2 rows × 8 bars ----------------
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            for (rowIdx in 0 until 2) {
                Row(
                    Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    for (col in 0 until 8) {
                        val slot = start + rowIdx * 8 + col
                        BarCell(
                            slot = slot,
                            pattern = song.getOrNull(slot) ?: -1,
                            selected = slot == cursor,
                            playing = playingList && playingBar == slot,
                            placeholder = slot > endSlot,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(5.dp))

        // ---------------- 3) Pattern rack ----------------
        SectionLabel("PATTERN RACK · ACTIVE $activeLetter")
        Spacer(Modifier.height(3.dp))
        Row(
            Modifier.fillMaxWidth().height(30.dp),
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
        Spacer(Modifier.height(3.dp))

        // ---------------- 4) Guide line (14dp) ----------------
        val guide = when {
            playingList -> "PLAYING BAR ${pad2(playingBar + 1)} · START STOPS"
            cursorPattern < 0 -> "BAR ${pad2(cursor + 1)} EMPTY · A PLACES PATTERN $activeLetter HERE"
            else -> "BAR ${pad2(cursor + 1)} = PATTERN ${patternLetter(cursorPattern)} · A SELECTS · X CLEARS"
        }
        Text(
            guide,
            fontFamily = FontFamily.Monospace,
            fontSize = 9.5.sp,
            lineHeight = 11.5.sp,
            fontWeight = FontWeight.Medium,
            color = Palette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.height(14.dp),
        )
    }
}

/**
 * One bar block on the playlist timeline. Filled bars show the pattern letter,
 * empty bars a faint plus. The selected bar carries a bright 2.5dp outline; the
 * playing bar is filled with mirror chrome and gets a top plate.
 */
@Composable
private fun BarCell(
    slot: Int,
    pattern: Int,
    selected: Boolean,
    playing: Boolean,
    placeholder: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    if (placeholder) {
        Box(
            modifier
                .clip(shape)
                .background(Palette.Panel.copy(alpha = 0.4f))
                .border(1.dp, Palette.Line.copy(alpha = 0.4f), shape),
        ) {
            // Disabled cell beyond the end of the arrangement.
        }
        return
    }

    val filled = pattern >= 0
    val chrome = playing || (selected && filled)
    val bgColor = when {
        filled -> Palette.PanelRaised
        selected -> mixColor(Palette.Panel, Palette.Accent, 0.12f)
        else -> Palette.Panel
    }
    val borderColor = when {
        selected -> Palette.AccentBright
        playing -> Palette.Accent
        filled -> Palette.LineStrong
        else -> Palette.Line.copy(alpha = 0.8f)
    }
    val borderWidth = if (selected) 2.5.dp else 1.dp
    val letterColor = when {
        chrome -> Palette.OnChrome
        filled -> Palette.Accent
        else -> Palette.TextFaint.copy(alpha = 0.8f)
    }
    val microColor = when {
        chrome -> Palette.OnChrome.copy(alpha = 0.78f)
        selected -> Palette.TextPrimary
        else -> Palette.TextFaint
    }

    Box(
        modifier
            .clip(shape)
            .then(
                if (chrome) Modifier.background(chromeBrush(), shape)
                else Modifier.background(bgColor, shape)
            )
            .border(borderWidth, borderColor, shape)
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (playing) {
            // Chrome top plate marks the bar currently sounding.
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 4.dp)
                    .fillMaxWidth(0.5f)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(Palette.OnChrome.copy(alpha = 0.85f))
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (filled) patternLetter(pattern) else "+",
                fontFamily = FontFamily.Monospace,
                fontSize = if (filled) 26.sp else 22.sp,
                lineHeight = if (filled) 27.sp else 24.sp,
                fontWeight = FontWeight.Black,
                color = letterColor,
                maxLines = 1,
            )
            Text(
                "BAR ${pad2(slot + 1)}",
                fontFamily = FontFamily.Monospace,
                fontSize = 7.5.sp,
                lineHeight = 9.sp,
                fontWeight = FontWeight.Bold,
                color = microColor,
                maxLines = 1,
            )
        }
    }
}

/** One pill in the pattern rack: pattern letter and how many bars use it. */
@Composable
private fun PatternPill(letter: String, active: Boolean, uses: Int, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier
            .clip(shape)
            .then(
                if (active) Modifier.background(chromeBrush(), shape)
                else Modifier.background(Palette.Panel, shape)
            )
            .border(
                width = 1.dp,
                color = when {
                    active -> Palette.AccentBright
                    uses > 0 -> Palette.LineStrong
                    else -> Palette.Line
                },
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
            fontWeight = FontWeight.Black,
            color = when {
                active -> Palette.OnChrome
                uses > 0 -> Palette.Accent
                else -> Palette.TextFaint
            },
            maxLines = 1,
        )
        Text(
            "×$uses",
            fontFamily = FontFamily.Monospace,
            fontSize = 6.5.sp,
            lineHeight = 7.5.sp,
            fontWeight = FontWeight.Bold,
            color = when {
                active -> Palette.OnChrome.copy(alpha = 0.75f)
                uses > 0 -> Palette.Accent.copy(alpha = 0.9f)
                else -> Palette.TextFaint.copy(alpha = 0.7f)
            },
            maxLines = 1,
        )
    }
}
