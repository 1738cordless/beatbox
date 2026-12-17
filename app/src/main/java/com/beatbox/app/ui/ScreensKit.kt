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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.audio.KitInfo
import com.beatbox.app.model.ROWS

/**
 * KITS — three clear columns: the eight tracks on the left, the kits in the
 * middle, and the sounds of the selected kit on the right.
 *
 * Controller: ◀▶ switches kit, ▲▼ moves through the kit's sounds (previewing
 * as you move), A assigns the sound to the selected track, X imports a kit ZIP,
 * Y opens the kit menu (import ZIP/WAVs, kits folder, rescan, delete kit).
 */
@Composable
fun KitScreen(state: UiState) {
    val labels = labelsFor(state)
    val focusRow = state.cursor.row.coerceIn(0, ROWS - 1)
    val focusLabel = labels.getOrElse(focusRow) { "TRACK ${focusRow + 1}" }
    val kits = state.kits
    val kitIndex = state.kitIndex.coerceIn(0, (kits.size - 1).coerceAtLeast(0))
    val kit: KitInfo? = kits.getOrNull(kitIndex)
    val kitSounds = kitSounds(state)
    val kitCursor = state.kitCursor.coerceIn(0, (kitSounds.size - 1).coerceAtLeast(0))
    val selected = kitSounds.getOrNull(kitCursor)
    val listState = rememberLazyListState()
    LaunchedEffect(kitIndex, kitCursor, kitSounds.size) {
        listState.scrollToItem((kitCursor - 1).coerceIn(0, (kitSounds.size - 1).coerceAtLeast(0)))
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "KIT & SOUNDS",
            tag = "${kits.size} KIT${if (kits.size == 1) "" else "S"} · ${state.library.size} SOUNDS",
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    KeyCap("X")
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "IMPORT ZIP",
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp,
                        color = Palette.TextFaint,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Spacer(Modifier.width(12.dp))
                    KeyCap("Y")
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "KIT MENU",
                        fontSize = 9.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp,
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
            // ---------------- Left: the eight tracks ----------------
            ChromePanel(
                modifier = Modifier.width(164.dp).fillMaxHeight(),
                padding = PaddingValues(6.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    SectionLabel("TRACKS")
                    Spacer(Modifier.height(3.dp))
                    for (r in 0 until ROWS) {
                        val focused = r == focusRow
                        val assignedId = state.project.rows.getOrNull(r)?.soundId
                        val assigned = state.library.firstOrNull { it.id == assignedId }?.name ?: "—"
                        Row(
                            Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .then(if (focused) Modifier.background(selectionBrush()) else Modifier)
                                .padding(horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${r + 1} ${labels.getOrElse(r) { "" }}",
                                modifier = Modifier.width(56.dp),
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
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
                                fontSize = 8.5.sp,
                                lineHeight = 11.sp,
                                color = if (focused) Palette.OnChrome.copy(alpha = 0.72f) else Palette.TextFaint,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "A ASSIGNS TO TRACK ${focusRow + 1}",
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.5.sp,
                        color = Palette.TextFaint,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // ---------------- Middle: kits ----------------
            ChromePanel(
                modifier = Modifier.width(142.dp).fillMaxHeight(),
                padding = PaddingValues(6.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    SectionLabel("KITS")
                    Spacer(Modifier.height(3.dp))
                    Column(
                        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        for ((i, k) in kits.withIndex()) {
                            val focused = i == kitIndex
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(30.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .then(if (focused) Modifier.background(selectionBrush()) else Modifier)
                                    .padding(horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    k.name,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 10.5.sp,
                                    lineHeight = 12.sp,
                                    fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
                                    color = if (focused) Palette.OnChrome else Palette.TextPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    "${k.soundIds.size}",
                                    fontSize = 9.sp,
                                    color = if (focused) Palette.OnChrome.copy(alpha = 0.72f) else Palette.TextFaint,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "◀▶ SWITCH KIT",
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.5.sp,
                        color = Palette.TextFaint,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "SHARED BY EVERY PROJECT",
                        fontSize = 7.5.sp,
                        lineHeight = 9.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.4.sp,
                        color = Palette.TextFaint,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            // ---------------- Right: sounds of the selected kit ----------------
            ChromePanel(
                modifier = Modifier.weight(1f).fillMaxHeight(),
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionLabel("SOUND LIBRARY · ${(kit?.name ?: "NO KIT").uppercase()}")
                        Spacer(Modifier.width(8.dp))
                        Text(
                            selected?.name?.uppercase() ?: "",
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.End,
                            fontSize = 9.sp,
                            lineHeight = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.5.sp,
                            color = Palette.Accent,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (kitSounds.isEmpty()) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                if (kits.isEmpty()) "Loading kits…" else "This kit has no sounds",
                                fontSize = 11.sp,
                                color = Palette.TextFaint,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            state = listState,
                            contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            itemsIndexed(kitSounds, key = { _, info -> info.id }) { index, info ->
                                val selectedRow = index == kitCursor
                                val usedBy = state.project.rows.mapIndexedNotNull { r, row -> if (row.soundId == info.id) r else null }
                                KitSoundRow(
                                    index = index,
                                    info = info,
                                    selected = selectedRow,
                                    usedBy = usedBy,
                                    focusRow = focusRow,
                                    modifier = Modifier.fillMaxWidth().height(34.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KitSoundRow(
    index: Int,
    info: com.beatbox.app.audio.SoundInfo,
    selected: Boolean,
    usedBy: List<Int>,
    focusRow: Int,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(5.dp)
    val ink = if (selected) Palette.OnChrome else Palette.TextPrimary
    val quiet = if (selected) Palette.OnChrome.copy(alpha = 0.7f) else Palette.TextFaint
    Row(
        modifier
            .clip(shape)
            .then(if (selected) Modifier.background(selectionBrush()) else Modifier)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected) "▶" else (index + 1).toString().padStart(2, '0'),
            modifier = Modifier.width(20.dp),
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = quiet,
            maxLines = 1,
        )
        Text(
            info.name,
            modifier = Modifier.weight(1f),
            fontSize = 12.5.sp,
            lineHeight = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = ink,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        if (usedBy.contains(focusRow)) {
            Spacer(Modifier.width(6.dp))
            Badge(
                "ON TRACK ${focusRow + 1}",
                if (selected) Palette.OnChrome else Palette.Accent,
                if (selected) Palette.OnChrome.copy(alpha = 0.14f) else Palette.AccentWash,
            )
        } else if (usedBy.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Text(
                usedBy.joinToString(",") { "T${it + 1}" },
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Medium,
                color = quiet,
                maxLines = 1,
            )
        }
    }
}
