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
 * KIT: sound browser. Eight-row summary on the left (which sound is on each
 * row, which row is being assigned), scrollable library on the right with
 * CORE / IMPORTED tags and an IN USE tag for the assigned sound.
 */
@Composable
fun KitScreen(state: UiState) {
    val labels = labelsFor(state)
    val listState = rememberLazyListState()
    val focusRow = state.cursor.row.coerceIn(0, ROWS - 1)
    val focusLabel = labels.getOrElse(focusRow) { "ROW ${focusRow + 1}" }

    LaunchedEffect(state.kitCursor, state.library.size) {
        if (state.library.isNotEmpty()) {
            val target = (state.kitCursor - 2).coerceIn(0, state.library.size - 1)
            listState.scrollToItem(target)
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(22.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("SOUND BROWSER", style = LabelStyle, maxLines = 1)
            Spacer(Modifier.weight(1f))
            Text(
                "ASSIGN TO $focusLabel ROW",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                color = Palette.Amber,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(4.dp))

        Row(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Left: row summary.
            val leftShape = RoundedCornerShape(6.dp)
            Column(
                Modifier
                    .width(132.dp)
                    .fillMaxHeight()
                    .clip(leftShape)
                    .background(Palette.Panel)
                    .border(1.dp, Palette.Line, leftShape)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                for (r in 0 until ROWS) {
                    val focused = r == focusRow
                    val assignedId = state.project.rows.getOrNull(r)?.soundId
                    val assigned = state.library.firstOrNull { it.id == assignedId }?.name ?: "—"
                    Row(
                        Modifier.weight(1f).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .width(2.5.dp)
                                .height(13.dp)
                                .clip(RoundedCornerShape(1.25.dp))
                                .background(if (focused) Palette.Amber else Color.Transparent)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            labels.getOrNull(r) ?: "",
                            modifier = Modifier.width(46.dp),
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                            color = if (focused) Palette.TextPrimary else Palette.TextFaint,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.width(3.dp))
                        Text(
                            assigned,
                            modifier = Modifier.weight(1f),
                            fontSize = 9.5.sp,
                            color = if (focused) Palette.TextMuted else Palette.TextFaint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Right: library list.
            val listShape = RoundedCornerShape(6.dp)
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(listShape)
                    .background(Palette.Panel)
                    .border(1.dp, Palette.Line, listShape)
            ) {
                if (state.library.isEmpty()) {
                    Text(
                        "No sounds available",
                        modifier = Modifier.align(Alignment.Center),
                        fontSize = 12.sp,
                        color = Palette.TextMuted,
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(5.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        itemsIndexed(state.library, key = { _, item -> item.id }) { i, info ->
                            val selected = i == state.kitCursor
                            val inUse = state.project.rows.getOrNull(focusRow)?.soundId == info.id
                            val rowShape = RoundedCornerShape(4.dp)
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(31.dp)
                                    .clip(rowShape)
                                    .background(if (selected) Palette.PanelHigh else Color.Transparent)
                                    .border(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) Palette.Amber else Color.Transparent,
                                        shape = rowShape,
                                    )
                                    .padding(horizontal = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    info.name,
                                    modifier = Modifier.weight(1f),
                                    fontSize = 12.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) Palette.TextPrimary else Palette.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (inUse) {
                                    Spacer(Modifier.width(6.dp))
                                    Badge("IN USE", Palette.Amber, Palette.AmberWash)
                                }
                                Spacer(Modifier.width(8.dp))
                                if (info.builtin) {
                                    Text(
                                        "CORE",
                                        fontSize = 7.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp,
                                        color = Palette.TextFaint,
                                        maxLines = 1,
                                    )
                                } else {
                                    Text(
                                        "IMPORTED",
                                        fontSize = 7.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.sp,
                                        color = Palette.TextMuted,
                                        maxLines = 1,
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
