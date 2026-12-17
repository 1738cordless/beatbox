package com.beatbox.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.ROWS

/**
 * KIT & SOUNDS: the selected track on the left, the shared sound library on the
 * right (built-in kit, then imported WAVs). The library is stored once in the
 * app's active storage, so imported sounds stay available in every project.
 */
@Composable
fun KitScreen(state: UiState) {
    val labels = labelsFor(state)
    val listState = rememberLazyListState()
    val focusRow = state.cursor.row.coerceIn(0, ROWS - 1)
    val focusLabel = labels.getOrElse(focusRow) { "ROW ${focusRow + 1}" }
    val builtinCount = state.library.count { it.builtin }
    val importedCount = state.library.size - builtinCount
    val selected = state.library.getOrNull(state.kitCursor)

    LaunchedEffect(state.kitCursor, state.library.size) {
        if (state.library.isNotEmpty()) {
            // +1/+2 for section headers; keeps the cursor roughly mid-window.
            listState.scrollToItem((state.kitCursor - 1).coerceIn(0, state.library.size + 1))
        }
    }

    Column(Modifier.fillMaxSize()) {
        // Header.
        Row(
            Modifier.fillMaxWidth().height(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("KIT & SOUNDS", fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp, color = Palette.TextPrimary, maxLines = 1)
            Spacer(Modifier.width(8.dp))
            Text(
                "$builtinCount BUILT-IN · $importedCount IMPORTED",
                fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Text(
                "SHARED BY EVERY PROJECT · X ADDS WAVS",
                fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(4.dp))

        Row(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Left: the eight tracks and the sound currently loaded on each.
            val leftShape = RoundedCornerShape(6.dp)
            Column(
                Modifier
                    .width(168.dp)
                    .fillMaxHeight()
                    .clip(leftShape)
                    .background(Palette.Panel)
                    .border(1.dp, Palette.Line, leftShape)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Row(Modifier.fillMaxWidth().height(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("TRACK", style = MicroStyle, modifier = Modifier.width(40.dp))
                    Text("SOUND", style = MicroStyle)
                }
                for (r in 0 until ROWS) {
                    val focused = r == focusRow
                    val assignedId = state.project.rows.getOrNull(r)?.soundId
                    val assigned = state.library.firstOrNull { it.id == assignedId }?.name ?: "—"
                    Row(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(vertical = 1.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (focused) Palette.AccentWash else Color.Transparent)
                            .padding(horizontal = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(15.dp)
                                .clip(RoundedCornerShape(1.5.dp))
                                .then(if (focused) Modifier.background(chromeBrush(horizontal = false)) else Modifier)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "${r + 1} ${labels.getOrNull(r) ?: ""}",
                            modifier = Modifier.width(62.dp),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp,
                            color = if (focused) Palette.TextPrimary else Palette.TextMuted,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            assigned,
                            modifier = Modifier.weight(1f),
                            fontSize = 10.sp,
                            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (focused) Palette.TextPrimary else Palette.TextFaint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    "Assigning to track ${focusRow + 1} · $focusLabel",
                    fontSize = 8.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Palette.Accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Right: shared library, split into built-in and imported sections.
            val listShape = RoundedCornerShape(6.dp)
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(listShape)
                    .background(Palette.Panel)
                    .border(1.dp, Palette.Line, listShape)
            ) {
                Row(
                    Modifier.fillMaxWidth().height(20.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("SOUND LIBRARY", style = MicroStyle)
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (selected != null) "SELECTED: ${selected.name.uppercase()}" else "",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        color = Palette.Accent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (state.library.isEmpty()) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No sounds available", fontSize = 12.sp, color = Palette.TextMuted)
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 5.dp, vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        item(key = "hdr-builtin") { SectionHeader("BUILT-IN KIT", builtinCount) }
                        itemsIndexed(state.library.take(builtinCount), key = { _, item -> item.id }) { i, info ->
                            KitRow(state, i, info, focusRow)
                        }
                        if (importedCount > 0) {
                            item(key = "hdr-imported") { SectionHeader("IMPORTED WAVS", importedCount) }
                            itemsIndexed(state.library.drop(builtinCount), key = { _, item -> item.id }) { j, info ->
                                KitRow(state, builtinCount + j, info, focusRow)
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
        Text("$title · $count", fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = Palette.TextFaint, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Box(Modifier.weight(1f).height(1.dp).background(Palette.Line))
    }
}

@Composable
private fun KitRow(state: UiState, index: Int, info: com.beatbox.app.audio.SoundInfo, focusRow: Int) {
    val selected = index == state.kitCursor
    val usingRows = state.project.rows.mapIndexedNotNull { r, rs -> if (rs.soundId == info.id) r else null }
    val inUseHere = usingRows.contains(focusRow)
    val rowShape = RoundedCornerShape(4.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(33.dp)
            .clip(rowShape)
            .background(if (selected) Palette.AccentWash else Color.Transparent)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Palette.AccentBright else Color.Transparent,
                shape = rowShape,
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected) "▶" else "${index + 1}",
            modifier = Modifier.width(16.dp),
            fontSize = if (selected) 9.sp else 8.5.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Palette.AccentBright else Palette.TextFaint,
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            info.name,
            modifier = Modifier.weight(1f),
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) Palette.TextPrimary else Palette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (inUseHere) {
            Badge("ON TRACK ${focusRow + 1}", Palette.Accent, Palette.AccentWash)
        } else if (usingRows.isNotEmpty()) {
            val rows = usingRows.take(2).joinToString(",") { (it + 1).toString() } + if (usingRows.size > 2) "…" else ""
            Badge("ROW $rows", Palette.TextMuted, Palette.PanelHigh)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (info.builtin) "KIT" else "WAV",
            fontSize = 7.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            color = if (info.builtin) Palette.TextFaint else Palette.Accent,
            maxLines = 1,
        )
    }
}
