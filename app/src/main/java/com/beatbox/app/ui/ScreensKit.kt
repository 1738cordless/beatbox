package com.beatbox.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.audio.SoundInfo
import com.beatbox.app.model.ROWS

/**
 * KIT & SOUNDS: the eight tracks and their assigned sounds on the left, the
 * shared sound library on the right (built-in kit, then imported WAVs). The
 * library lives once in the app's active storage, so imported sounds stay
 * available in every project. Selected track and selected sound are drawn on a
 * chrome fill so the two active rows read instantly.
 */
@Composable
fun KitScreen(state: UiState) {
    val labels = labelsFor(state)
    val listState = rememberLazyListState()
    val focusRow = state.cursor.row.coerceIn(0, ROWS - 1)
    val focusLabel = labels.getOrElse(focusRow) { "ROW ${focusRow + 1}" }
    val builtins = state.library.filter { it.builtin }
    val importeds = state.library.filter { !it.builtin }
    val builtinCount = builtins.size
    val importedCount = importeds.size
    val selected = state.library.getOrNull(state.kitCursor)

    LaunchedEffect(state.kitCursor, state.library.size) {
        // +2 for section headers; keeps the cursor roughly mid-window.
        listState.scrollToItem((state.kitCursor - 1).coerceIn(0, state.library.size + 1))
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "KIT & SOUNDS",
            tag = "$builtinCount BUILT-IN · $importedCount IMPORTED · SHARED BY EVERY PROJECT",
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KeyCap("X")
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "IMPORT WAVS",
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.0.sp,
                        color = Palette.TextFaint,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            },
        )
        Spacer(Modifier.height(4.dp))

        Row(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Left: the eight tracks and the sound currently loaded on each.
            ChromePanel(
                modifier = Modifier.width(176.dp).fillMaxHeight(),
                padding = PaddingValues(6.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    SectionLabel("TRACKS")
                    Spacer(Modifier.height(4.dp))
                    for (r in 0 until ROWS) {
                        val focused = r == focusRow
                        val assignedId = state.project.rows.getOrNull(r)?.soundId
                        val assigned = state.library.firstOrNull { it.id == assignedId }?.name ?: "—"
                        Row(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .then(if (focused) Modifier.background(chromeBrush()) else Modifier.background(Color.Transparent))
                                .padding(horizontal = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${r + 1} ${labels.getOrElse(r) { "" }}",
                                modifier = Modifier.width(60.dp),
                                fontSize = 9.5.sp,
                                lineHeight = 11.sp,
                                fontWeight = FontWeight.Black,
                                letterSpacing = 0.4.sp,
                                color = if (focused) Palette.OnChrome else Palette.TextMuted,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                assigned,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.End,
                                fontSize = 9.sp,
                                lineHeight = 11.sp,
                                fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
                                color = if (focused) Palette.OnChrome else Palette.TextFaint,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Selected track: #${focusRow + 1} $focusLabel",
                        fontSize = 8.5.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = Palette.Accent,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Right: shared library, split into built-in and imported sections.
            ChromePanel(
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionLabel("SOUND LIBRARY")
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (selected != null) selected.name.uppercase() else "",
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.End,
                            fontSize = 8.5.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp,
                            color = Palette.Accent,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (state.library.isEmpty()) {
                        Box(
                            Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("No sounds available", fontSize = 12.sp, color = Palette.TextMuted)
                        }
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = PaddingValues(4.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            item(key = "hdr-builtin") { SectionHeader("BUILT-IN KIT", builtinCount) }
                            itemsIndexed(builtins, key = { _, item -> item.id }) { i, info ->
                                KitRow(state, i, info, focusRow)
                            }
                            if (importedCount > 0) {
                                item(key = "hdr-imported") { SectionHeader("IMPORTED WAVS", importedCount) }
                                itemsIndexed(importeds, key = { _, item -> item.id }) { j, info ->
                                    KitRow(state, builtinCount + j, info, focusRow)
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
private fun SectionHeader(title: String, count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(start = 4.dp, top = 3.dp, bottom = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$title · $count",
            fontSize = 8.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.2.sp,
            color = Palette.TextFaint,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(6.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Palette.Line))
    }
}

@Composable
private fun KitRow(state: UiState, index: Int, info: SoundInfo, focusRow: Int) {
    val selected = index == state.kitCursor
    val usingRows = state.project.rows.mapIndexedNotNull { r, rs -> if (rs.soundId == info.id) r else null }
    val inUseHere = usingRows.contains(focusRow)
    val badgeText = Palette.OnChrome
    val badgeWash = Palette.OnChrome.copy(alpha = 0.14f)
    Row(
        Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(RoundedCornerShape(5.dp))
            .then(if (selected) Modifier.background(chromeBrush()) else Modifier.background(Color.Transparent))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected) "▶" else "${index + 1}",
            modifier = Modifier.width(16.dp),
            fontSize = if (selected) 9.sp else 8.5.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Palette.OnChrome else Palette.TextFaint,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            info.name,
            modifier = Modifier.weight(1f),
            fontSize = 13.sp,
            lineHeight = 15.sp,
            fontWeight = if (selected) FontWeight.Black else FontWeight.SemiBold,
            color = if (selected) Palette.OnChrome else Palette.TextPrimary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        if (inUseHere) {
            if (selected) {
                Badge("ON TRACK ${focusRow + 1}", badgeText, badgeWash)
            } else {
                Badge("ON TRACK ${focusRow + 1}", Palette.Accent, Palette.AccentWash)
            }
        } else if (usingRows.isNotEmpty()) {
            val rows = usingRows.take(2).joinToString(",") { (it + 1).toString() } +
                if (usingRows.size > 2) "…" else ""
            if (selected) {
                Badge("ROW $rows", badgeText, badgeWash)
            } else {
                Badge("ROW $rows", Palette.TextMuted, Palette.PanelHigh)
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (info.builtin) "KIT" else "WAV",
            fontSize = 8.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.sp,
            color = when {
                selected -> Palette.OnChrome
                info.builtin -> Palette.TextFaint
                else -> Palette.Accent
            },
            maxLines = 1,
            softWrap = false,
        )
    }
}
