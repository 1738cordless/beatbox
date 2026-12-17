package com.beatbox.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.audio.EngineStatus
import com.beatbox.app.model.Hit
import com.beatbox.app.model.ROWS
import com.beatbox.app.model.STEPS
import kotlin.math.roundToInt

@Composable
fun BeatboxApp(vm: BeatboxViewModel) {
    val state by vm.state.collectAsState()
    val playhead by vm.playhead.collectAsState()

    Box(Modifier.fillMaxSize().background(Palette.Graphite)) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            TopStrip(state, playhead)
            Spacer(Modifier.height(6.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (state.screen) {
                    Screen.BEAT -> BeatScreen(state, playhead)
                    Screen.KIT -> KitScreen(state)
                }
            }
            Spacer(Modifier.height(6.dp))
            HintBar(state)
        }

        state.overlay?.let { overlay ->
            OverlayHost(overlay, state)
        }

        state.toast?.let { toast ->
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 58.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Palette.PanelHigh)
                    .border(1.dp, Palette.LineStrong, RoundedCornerShape(6.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(toast, fontSize = 12.sp, color = Palette.TextPrimary, fontWeight = FontWeight.Medium)
            }
        }
    }
}

fun labelsFor(state: UiState): List<String> = (0 until ROWS).map { r ->
    val id = state.project.rows.getOrNull(r)?.soundId
    val name = state.library.firstOrNull { it.id == id }?.name ?: UiState.DEFAULT_ROW_LABELS[r]
    rowLabelOf(name)
}

@Composable
private fun TopStrip(state: UiState, playhead: Int) {
    val playing = state.playing
    val stepText = if (playing && playhead >= 0) {
        "STEP " + (playhead + 1).toString().padStart(2, '0') + "/16"
    } else {
        "STEP --/16"
    }
    Row(
        Modifier.fillMaxWidth().height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "BEATBOX",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 3.2.sp,
            color = Palette.TextPrimary,
        )
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .width(7.dp)
                .height(7.dp)
                .clip(CircleShape)
                .background(if (playing) Palette.Amber else Palette.TextFaint)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            if (playing) "PLAYING" else "STOPPED",
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.3.sp,
            color = if (playing) Palette.Amber else Palette.TextMuted,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            stepText,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Medium,
            color = Palette.TextFaint,
        )
        Box(Modifier.weight(1f).padding(horizontal = 10.dp), contentAlignment = Alignment.CenterEnd) {
            val readout = contextReadout(state)
            if (readout != null) {
                Text(
                    readout,
                    fontSize = 11.sp,
                    color = Palette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        TopChip("TEMPO", "${state.project.bpm.roundToInt()} BPM", state.cursor.focus == Focus.TEMPO)
        Spacer(Modifier.width(8.dp))
        TopChip("SWING", "${state.project.swing.roundToInt()}%", state.cursor.focus == Focus.SWING)
    }
}

private fun contextReadout(state: UiState): String? {
    if (state.overlay != null || state.screen != Screen.BEAT) return null
    val c = state.cursor
    if (c.focus == Focus.TEMPO) return "BPM  ${state.project.bpm.roundToInt()}  ·  ▲▼ select field"
    if (c.focus == Focus.SWING) return "SWING  ${state.project.swing.roundToInt()}%"
    val labels = labelsFor(state)
    val hit = state.project.pattern.getOrNull(c.row)?.getOrNull(c.step)
    val lbl = labels.getOrNull(c.row) ?: ""
    val step = (c.step + 1).toString().padStart(2, '0')
    return if (hit == null) {
        "$lbl $step · EMPTY"
    } else {
        val pct = (hit.velocity * 100).roundToInt()
        val pitch = (if (hit.semis >= 0) "+" else "") + hit.semis
        "$lbl $step · VEL $pct% · PITCH $pitch st"
    }
}

@Composable
private fun TopChip(label: String, value: String, focused: Boolean) {
    Column(
        Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(if (focused) Palette.PanelHigh else Palette.Panel)
            .border(if (focused) 1.5.dp else 1.dp, if (focused) Palette.Amber else Palette.Line, RoundedCornerShape(5.dp))
            .padding(horizontal = 10.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            label,
            fontSize = 8.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            color = if (focused) Palette.Amber else Palette.TextFaint,
            lineHeight = 9.sp,
        )
        Text(
            value,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
            lineHeight = 14.sp,
        )
    }
}

// ---------------------------------------------------------------------------
// Beat screen (channel rack)
// ---------------------------------------------------------------------------

@Composable
fun BeatScreen(state: UiState, playhead: Int) {
    val labels = labelsFor(state)
    val rows = state.project.rows
    val pattern = state.project.pattern
    val cursorOnGrid = state.cursor.focus == Focus.GRID

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(76.dp).fillMaxHeight()) {
            for (r in 0 until ROWS) {
                val rs = rows.getOrNull(r)
                RowLabel(
                    label = labels.getOrNull(r) ?: "",
                    focused = cursorOnGrid && state.cursor.row == r,
                    muted = rs?.mute ?: false,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            for (r in 0 until ROWS) {
                val muted = rows.getOrNull(r)?.mute ?: false
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    for (beat in 0 until 4) {
                        Row(
                            Modifier.weight(1f).fillMaxHeight(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            for (i in 0 until 4) {
                                val step = beat * 4 + i
                                val hit = pattern.getOrNull(r)?.getOrNull(step)
                                val idx = r * STEPS + step
                                BeatCell(
                                    hit = hit,
                                    selected = cursorOnGrid && state.cursor.row == r && state.cursor.step == step,
                                    playing = playhead == step,
                                    muted = muted,
                                    flashActive = state.flashCell == idx,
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
}

@Composable
private fun RowLabel(label: String, focused: Boolean, muted: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(20.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (focused) Palette.Amber else Color.Transparent)
        )
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.7.sp,
                color = when {
                    muted -> Palette.TextFaint
                    focused -> Palette.TextPrimary
                    else -> Palette.TextMuted
                },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            if (muted) {
                Text(
                    "MUTED",
                    fontSize = 7.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    color = Palette.Danger,
                )
            }
        }
    }
}

private fun hitColor(velocity: Float): Color {
    return if (velocity <= 1f) {
        val t = ((velocity - 0.1f) / 0.9f).coerceIn(0f, 1f)
        lerpColor(Palette.AmberDeep, Palette.Amber, t)
    } else {
        lerpColor(Palette.Amber, Palette.AmberBright, ((velocity - 1f) / 0.5f).coerceIn(0f, 1f))
    }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = 1f,
)

@Composable
private fun BeatCell(
    hit: Hit?,
    selected: Boolean,
    playing: Boolean,
    muted: Boolean,
    flashActive: Boolean,
    flashKey: Int,
    modifier: Modifier = Modifier,
) {
    val flash = remember { Animatable(0f) }
    if (flashActive) {
        LaunchedEffect(flashKey) {
            flash.snapTo(1f)
            flash.animateTo(0f, tween(durationMillis = 180, easing = LinearEasing))
        }
    }
    val shape = RoundedCornerShape(3.dp)
    val fill = when {
        hit != null -> hitColor(hit.velocity).copy(alpha = if (muted) 0.32f else 1f)
        else -> if (selected) Palette.PanelRaised else Palette.Panel
    }
    Box(
        modifier
            .padding(vertical = 2.dp)
            .fillMaxSize()
            .clip(shape)
            .background(fill)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Palette.TextPrimary else Palette.Line,
                shape = shape,
            )
    ) {
        if (playing) {
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Palette.AmberBright)
            )
        }
        if (flash.value > 0.01f) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(Color.White.copy(alpha = flash.value * 0.32f))
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Kit screen (sound browser)
// ---------------------------------------------------------------------------

@Composable
fun KitScreen(state: UiState) {
    val labels = labelsFor(state)
    val listState = rememberLazyListState()
    val focusRow = state.cursor.row

    LaunchedEffect(state.kitCursor) {
        val maxIdx = (state.library.size - 1).coerceAtLeast(0)
        listState.scrollToItem((state.kitCursor - 2).coerceIn(0, maxIdx))
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("SOUND BROWSER", style = LabelStyle)
            Spacer(Modifier.weight(1f))
            Text(
                "ASSIGN TO ${labels.getOrNull(focusRow) ?: ""} ROW",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                color = Palette.Amber,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(
                Modifier
                    .width(118.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Palette.Panel)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                for (r in 0 until ROWS) {
                    val assigned = state.project.rows.getOrNull(r)?.soundId
                    val inUse = state.library.firstOrNull { it.id == assigned }?.name ?: "—"
                    Row(
                        Modifier.weight(1f).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(14.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (r == focusRow) Palette.Amber else Color.Transparent)
                        )
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text(
                                labels.getOrNull(r) ?: "",
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 1.sp,
                                color = if (r == focusRow) Palette.TextPrimary else Palette.TextFaint,
                                maxLines = 1,
                            )
                            Text(
                                inUse,
                                fontSize = 10.sp,
                                color = if (r == focusRow) Palette.TextMuted else Palette.TextFaint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(6.dp))
                    .background(Palette.Panel)
            ) {
                if (state.library.isEmpty()) {
                    Text(
                        "No sounds available",
                        modifier = Modifier.align(Alignment.Center),
                        color = Palette.TextMuted,
                        fontSize = 12.sp,
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        itemsIndexed(state.library, key = { _, item -> item.id }) { i, info ->
                            val selected = i == state.kitCursor
                            val assignedHere = state.project.rows.getOrNull(focusRow)?.soundId == info.id
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(if (selected) Palette.PanelHigh else Color.Transparent)
                                    .border(
                                        width = if (selected) 1.5.dp else 0.dp,
                                        color = if (selected) Palette.Amber else Color.Transparent,
                                        shape = RoundedCornerShape(4.dp),
                                    )
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    info.name,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) Palette.TextPrimary else Palette.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (assignedHere) {
                                    Text(
                                        "IN USE",
                                        fontSize = 8.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.1.sp,
                                        color = Palette.Amber,
                                    )
                                    Spacer(Modifier.width(10.dp))
                                }
                                Text(
                                    if (info.builtin) "CORE" else "IMPORTED",
                                    fontSize = 8.sp,
                                    fontWeight = FontWeight.Medium,
                                    letterSpacing = 1.1.sp,
                                    color = Palette.TextFaint,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Hints and engine pill
// ---------------------------------------------------------------------------

data class Hint(val keys: List<String>, val label: String)

fun hintsFor(state: UiState): List<Hint> {
    state.overlay?.let { overlay ->
        return when (overlay) {
            is Overlay.Menu -> listOf(Hint(listOf("▲", "▼"), "Move"), Hint(listOf("A"), "Open"), Hint(listOf("B"), "Close"))
            is Overlay.RowMenu -> listOf(Hint(listOf("▲", "▼"), "Move"), Hint(listOf("A"), "Select"), Hint(listOf("B"), "Close"))
            is Overlay.Projects -> listOf(
                Hint(listOf("▲", "▼"), "Move"), Hint(listOf("A"), "Load"), Hint(listOf("X"), "Delete"), Hint(listOf("B"), "Close")
            )
            is Overlay.Confirm -> listOf(Hint(listOf("◀", "▶"), "Choose"), Hint(listOf("A"), "Confirm"), Hint(listOf("B"), "Cancel"))
            is Overlay.NameEditor -> listOf(
                Hint(listOf("D-PAD"), "Move"), Hint(listOf("A"), "Type"), Hint(listOf("X"), "Delete"),
                Hint(listOf("Y"), "Space"), Hint(listOf("START"), "Save"), Hint(listOf("B"), "Cancel"),
            )
            is Overlay.Message -> listOf(Hint(listOf("A"), "Close"))
            is Overlay.Storage -> listOf(Hint(listOf("▲", "▼"), "Move"), Hint(listOf("A"), "Select"), Hint(listOf("B"), "Back"))
            is Overlay.Update -> when (overlay.state) {
                UpdateUi.Checking -> listOf(Hint(listOf("◌"), "Checking for updates…"))
                is UpdateUi.Downloading -> listOf(Hint(listOf("◌"), "Downloading update…"))
                is UpdateUi.Ready -> listOf(Hint(listOf("A"), "Install update"), Hint(listOf("B"), "Close"))
                is UpdateUi.Available -> listOf(Hint(listOf("A"), "Download"), Hint(listOf("B"), "Close"))
                else -> listOf(Hint(listOf("A"), "Close"))
            }
        }
    }
    return when (val eng = state.engine) {
        is EngineUi.Loading -> listOf(Hint(listOf("◌"), "Starting audio engine…"))
        is EngineUi.Reconnecting -> listOf(Hint(listOf("A"), "Retry"), Hint(listOf("◌"), "Reconnecting to audio device…"))
        is EngineUi.Error -> listOf(Hint(listOf("A"), "Retry audio"), Hint(listOf("B"), "Retry audio"))
        is EngineUi.Ready -> when (state.screen) {
            Screen.KIT -> listOf(
                Hint(listOf("▲", "▼"), "Preview"), Hint(listOf("A"), "Assign to row"), Hint(listOf("X"), "Import WAV"),
                Hint(listOf("B"), "Back to beat"), Hint(listOf("SELECT"), "Menu"),
            )
            Screen.BEAT -> {
                val c = state.cursor
                if (state.aHeld) {
                    val hasHit = c.focus == Focus.GRID && state.project.pattern.getOrNull(c.row)?.getOrNull(c.step) != null
                    if (hasHit) {
                        listOf(
                            Hint(listOf("A", "▲▼"), "Volume"), Hint(listOf("A", "◀▶"), "Pitch"),
                            Hint(listOf("L2"), "Coarse"), Hint(listOf("B"), "Cancel"),
                        )
                    } else {
                        listOf(Hint(listOf("RELEASE A"), "Add hit"), Hint(listOf("B"), "Cancel"))
                    }
                } else if (state.l2Held) {
                    listOf(
                        Hint(listOf("L2+B"), "Undo"), Hint(listOf("L2+A"), "Redo"),
                        Hint(listOf("L2+X"), "Copy"), Hint(listOf("L2+Y"), "Paste"),
                        Hint(listOf("L2+◀▶"), "Jump a beat"),
                    )
                } else {
                    when (c.focus) {
                        Focus.TEMPO -> listOf(
                            Hint(listOf("◀", "▶"), "Tempo"), Hint(listOf("L2"), "±5 BPM"),
                            Hint(listOf("▲"), "Swing"), Hint(listOf("▼"), "Grid"), Hint(listOf("START"), "Play / stop"),
                        )
                        Focus.SWING -> listOf(
                            Hint(listOf("◀", "▶"), "Swing"), Hint(listOf("L2"), "±5%"),
                            Hint(listOf("▼"), "Tempo"), Hint(listOf("START"), "Play / stop"),
                        )
                        Focus.GRID -> listOf(
                            Hint(listOf("A"), "Toggle hit"), Hint(listOf("HOLD A+D-PAD"), "Edit hit"),
                            Hint(listOf("START"), "Play / stop"), Hint(listOf("X"), "Sound"),
                            Hint(listOf("Y"), "Row"), Hint(listOf("R1"), "Kit"), Hint(listOf("SELECT"), "Menu"),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HintBar(state: UiState) {
    val hints = hintsFor(state)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Palette.Panel)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            hints.forEach { hint -> HintItem(hint) }
        }
        Spacer(Modifier.width(10.dp))
        EnginePill(state.engine)
    }
}

@Composable
private fun HintItem(hint: Hint) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        hint.keys.forEach { key ->
            Box(
                Modifier
                    .padding(end = 3.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Palette.PanelHigh)
                    .border(1.dp, Palette.LineStrong, RoundedCornerShape(3.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text(key, style = KeyCapTextStyle, maxLines = 1)
            }
        }
        Spacer(Modifier.width(4.dp))
        Text(hint.label, style = HintLabelStyle, maxLines = 1)
    }
}

@Composable
private fun EnginePill(engine: EngineUi) {
    val text: String
    val color: Color
    when (engine) {
        is EngineUi.Loading -> {
            text = "STARTING"
            color = Palette.TextFaint
        }
        is EngineUi.Ready -> {
            val st: EngineStatus = engine.status
            val share = if (st.sharingMode == 0) "EXCL" else "SHARED"
            text = "${st.sampleRate / 1000.0} kHz · $share · ${st.framesPerBurst}f".let { it.replace(".0 kHz", " kHz") }
            color = Palette.TextFaint
        }
        is EngineUi.Reconnecting -> {
            text = "RECONNECTING"
            color = Palette.Amber
        }
        is EngineUi.Error -> {
            text = "AUDIO ERROR"
            color = Palette.Danger
        }
    }
    Text(
        text,
        fontFamily = FontFamily.Monospace,
        fontSize = 9.sp,
        letterSpacing = 0.4.sp,
        color = color,
        maxLines = 1,
        textAlign = TextAlign.End,
    )
}
