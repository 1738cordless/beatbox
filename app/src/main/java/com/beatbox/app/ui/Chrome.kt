package com.beatbox.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Top bar: brand, transport, position, screen switcher, pattern/mode chips,
// tempo/swing focus chips and a flexible context readout.
// ---------------------------------------------------------------------------

@Composable
fun TopBar(state: UiState, playhead: Int, bar: Int) {
    val playing = state.playing
    val screen = state.screen
    val focus = state.cursor.focus
    Column(Modifier.fillMaxWidth()) {
    Row(
        Modifier.fillMaxWidth().height(38.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "BEATBOX",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.2.sp,
            color = Palette.TextPrimary,
            maxLines = 1,
        )
        Spacer(Modifier.width(10.dp))

        // Transport: dot, state, glyph.
        Box(
            Modifier
                .width(7.dp)
                .height(7.dp)
                .clip(CircleShape)
                .background(if (playing) Palette.Accent else Palette.TextFaint)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            if (playing) "PLAYING" else "STOPPED",
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
            color = if (playing) Palette.Accent else Palette.TextMuted,
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            if (playing) "▶" else "■",
            fontSize = 9.sp,
            color = if (playing) Palette.Accent else Palette.TextFaint,
            maxLines = 1,
        )
        Spacer(Modifier.width(10.dp))

        // Position: step always, bar only in song mode.
        Text(
            stepReadout(playing, playhead),
            style = MonoStyle.copy(
                fontSize = 9.sp,
                color = if (playing) Palette.TextPrimary else Palette.TextFaint,
            ),
            maxLines = 1,
        )
        if (state.songMode) {
            Spacer(Modifier.width(6.dp))
            Text(
                barReadout(playing, bar, state.project.song.size),
                style = MonoStyle.copy(
                    fontSize = 9.sp,
                    color = if (playing) Palette.TextPrimary else Palette.TextFaint,
                ),
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(10.dp))

        // Screen switcher: teaches the L1 / R1 cycle.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹ ${screen.prev().title} · ",
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
            Text(
                screen.title,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.9.sp,
                color = Palette.Accent,
                maxLines = 1,
            )
            Text(
                " · ${screen.next().title} ›",
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
        }

        // Flexible context readout fills whatever width is left and ellipsizes.
        val context = contextReadout(state)
        if (context.isEmpty()) {
            Spacer(Modifier.weight(1f))
        } else {
            Text(
                context,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
                color = Palette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
            )
        }

        PatternChip(dirty = state.dirty, patternIndex = state.patternIndex)
        Spacer(Modifier.width(4.dp))
        ModeChip(songMode = state.songMode)
        Spacer(Modifier.width(4.dp))
        ValueChip(label = "TEMPO", value = "${state.project.bpm.roundToInt()} BPM", focused = focus == Focus.TEMPO)
        Spacer(Modifier.width(4.dp))
        ValueChip(label = "SWING", value = "${state.project.swing.roundToInt()}%", focused = focus == Focus.SWING)
    }
    Spacer(Modifier.height(2.dp))
    Box(Modifier.fillMaxWidth().height(2.dp).background(chromeBrush()))
    }
}

private fun stepReadout(playing: Boolean, playhead: Int): String =
    if (playing && playhead >= 0) "STEP ${pad2(playhead + 1)}/16" else "STEP --/16"

private fun barReadout(playing: Boolean, bar: Int, loopBars: Int): String {
    val len = loopBars.coerceAtLeast(1)
    return if (playing && bar >= 0) "BAR ${pad2(bar + 1)}/${pad2(len)}" else "BAR --/${pad2(len)}"
}

/** Context line for the current screen and cursor, or "" when nothing useful applies. */
private fun contextReadout(state: UiState): String {
    if (state.overlay != null) return ""
    val c = state.cursor
    val labels = labelsFor(state)
    val label = labels.getOrElse(c.row) { "ROW ${c.row + 1}" }
    return when (state.screen) {
        Screen.BEAT -> when (c.focus) {
            Focus.TEMPO -> "BPM ${state.project.bpm.roundToInt()} · ▲▼ change · ◀▶ Swing · B grid"
            Focus.SWING -> "SWING ${state.project.swing.roundToInt()}% · ▲▼ change · ◀▶ BPM · B grid"
            Focus.GRID -> {
                val hit = state.activePattern.hits.getOrNull(c.row)?.getOrNull(c.step)
                if (hit == null) {
                    "$label ${pad2(c.step + 1)} · EMPTY"
                } else {
                    val pct = (hit.velocity * 100f).roundToInt()
                    "$label ${pad2(c.step + 1)} · VEL $pct% · PITCH ${signedText(hit.semis)} st"
                }
            }
        }
        Screen.PADS -> if (state.padBank == PAD_BANK_B) "BANK B · LIBRARY SOUNDS" else "BANK A · ROW PADS"
        Screen.SOUND -> {
            val pName = SOUND_PARAM_LABELS.getOrElse(state.soundCursor) { "" }
            "$label · PARAM ${state.soundCursor + 1}/$SOUND_PARAM_COUNT · $pName"
        }
        Screen.PIANO -> {
            val pc = state.pianoCursor
            val inst = labels.getOrElse(5) { "808" }
            "808 ROLL · $inst · STEP ${pad2(pc.step + 1)} · ${signedText(pc.semis)} st ${semitoneName(pc.semis)}"
        }
        Screen.SONG -> {
            val slot = state.songCursor.coerceAtLeast(0)
            val pat = state.project.song.getOrNull(slot) ?: -1
            "BAR ${pad2(slot + 1)} · " + if (pat >= 0) "PATTERN ${patternLetter(pat)}" else "EMPTY · A PLACES ${patternLetter(state.patternIndex)}"
        }
        Screen.MIXER -> {
            val rs = state.project.rows.getOrNull(state.mixerCursor)
            "$label · ${panText(rs?.pan ?: 0f)}" + if (rs?.mute == true) " · MUTED" else ""
        }
        Screen.KIT -> "ASSIGN TO $label TRACK · ROW ${c.row + 1}"
    }
}

@Composable
private fun ValueChip(label: String, value: String, focused: Boolean) {
    val shape = RoundedCornerShape(4.dp)
    Column(
        Modifier
            .clip(shape)
            .background(if (focused) Palette.AccentWash else Palette.Panel)
            .border(if (focused) 1.5.dp else 1.dp, if (focused) Palette.AccentBright else Palette.Line, shape)
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            label,
            fontSize = 7.sp,
            lineHeight = 8.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
            color = if (focused) Palette.Accent else Palette.TextFaint,
            maxLines = 1,
        )
        Text(
            value,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun PatternChip(dirty: Boolean, patternIndex: Int) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        Modifier
            .clip(shape)
            .background(Palette.Panel)
            .border(1.dp, Palette.Line, shape)
            .padding(horizontal = 6.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "PAT ${patternLetter(patternIndex)}",
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            color = Palette.TextPrimary,
            maxLines = 1,
        )
        if (dirty) {
            Spacer(Modifier.width(4.dp))
            Box(Modifier.width(5.dp).height(5.dp).clip(CircleShape).background(Palette.Accent))
        }
    }
}

@Composable
private fun ModeChip(songMode: Boolean) {
    val shape = RoundedCornerShape(4.dp)
    Box(
        Modifier
            .clip(shape)
            .background(if (songMode) Palette.AccentWash else Palette.Panel)
            .border(1.dp, if (songMode) Palette.Accent else Palette.Line, shape)
            .padding(horizontal = 6.dp, vertical = 5.dp),
    ) {
        Text(
            if (songMode) "PLAYLIST" else "PATTERN",
            fontSize = 8.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
            color = if (songMode) Palette.Accent else Palette.TextMuted,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// Hint bar: FlowRow of keycap chips from hintsFor(state) + engine pill.
// ---------------------------------------------------------------------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HintBar(state: UiState) {
    val hints = hintsFor(state)
    val shape = RoundedCornerShape(5.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Palette.Panel)
            .border(1.dp, Palette.Line, shape)
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            hints.forEach { hint -> HintItem(hint) }
        }
        Spacer(Modifier.width(8.dp))
        EnginePill(state.engine)
    }
}

@Composable
private fun HintItem(hint: Hint) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        hint.keys.forEach { key ->
            KeyCap(key, modifier = Modifier.padding(end = 3.dp))
        }
        Spacer(Modifier.width(3.dp))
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
            val st = engine.status
            val rate = if (st.sampleRate > 0 && st.sampleRate % 1000 == 0) {
                "${st.sampleRate / 1000} kHz"
            } else {
                String.format(Locale.US, "%.1f kHz", st.sampleRate / 1000.0)
            }
            val share = if (st.sharingMode == 0) "EXCL" else "SHARED"
            text = "$rate · $share · ${st.framesPerBurst}f"
            color = Palette.TextFaint
        }
        is EngineUi.Reconnecting -> {
            text = "RECONNECTING"
            color = Palette.Accent
        }
        is EngineUi.Error -> {
            text = "AUDIO ERROR"
            color = Palette.Danger
        }
    }
    Text(
        text,
        fontFamily = FontFamily.Monospace,
        fontSize = 8.5.sp,
        letterSpacing = 0.4.sp,
        color = color,
        maxLines = 1,
        textAlign = TextAlign.End,
    )
}

// ---------------------------------------------------------------------------
// Toast banner (drawn on top of overlays, above the hint bar).
// ---------------------------------------------------------------------------

@Composable
fun ToastBanner(message: String, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier
            .padding(start = 24.dp, end = 24.dp, bottom = 52.dp)
            .widthIn(max = 520.dp)
            .clip(shape)
            .background(Palette.PanelHigh)
            .border(1.dp, Palette.AccentDeep, shape)
            .padding(horizontal = 14.dp, vertical = 6.dp),
    ) {
        Text(
            message,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Medium,
            color = Palette.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

// ---------------------------------------------------------------------------
// Engine gate: dims the screens while audio is not ready and surfaces errors.
// ---------------------------------------------------------------------------

@Composable
fun EngineGate(engine: EngineUi) {
    if (engine is EngineUi.Ready) return
    val shape = RoundedCornerShape(8.dp)
    val borderColor = when (engine) {
        is EngineUi.Error -> Palette.Danger.copy(alpha = 0.65f)
        is EngineUi.Reconnecting -> Palette.Accent.copy(alpha = 0.65f)
        else -> Palette.LineStrong
    }
    Box(
        Modifier.fillMaxSize().background(Palette.GateScrim),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 440.dp)
                .clip(shape)
                .background(Palette.PanelRaised)
                .border(1.dp, borderColor, shape)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (engine) {
                is EngineUi.Loading -> {
                    Text(
                        "STARTING",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.2.sp,
                        color = Palette.TextMuted,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Preparing the audio engine and sounds…",
                        fontSize = 11.5.sp,
                        color = Palette.TextMuted,
                        textAlign = TextAlign.Center,
                    )
                }
                is EngineUi.Reconnecting -> {
                    Text(
                        "RECONNECTING",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.2.sp,
                        color = Palette.Accent,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Waiting for the audio device. Press A to retry.",
                        fontSize = 11.5.sp,
                        color = Palette.TextMuted,
                        textAlign = TextAlign.Center,
                    )
                }
                is EngineUi.Error -> {
                    Text(
                        "AUDIO ERROR",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 2.2.sp,
                        color = Palette.Danger,
                        maxLines = 1,
                    )
                    Spacer(Modifier.height(5.dp))
                    Text(
                        engine.message.ifBlank { "The audio stream could not be started." },
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = Palette.TextPrimary,
                        textAlign = TextAlign.Center,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KeyCap("A")
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Retry audio",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Palette.Accent,
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            "CODE ${engine.code}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            color = Palette.TextFaint,
                            maxLines = 1,
                        )
                    }
                }
                is EngineUi.Ready -> Unit
            }
        }
    }
}


// ---------------------------------------------------------------------------
// Tab rail: always-visible left navigation strip. Touch or selectScreen().
// ---------------------------------------------------------------------------

@Composable
fun TabRail(state: UiState, onSelect: (Screen) -> Unit) {
    val shape = RoundedCornerShape(5.dp)
    Column(
        Modifier
            .width(44.dp)
            .fillMaxHeight()
            .clip(shape)
            .background(Palette.Panel)
            .border(1.dp, Palette.Line, shape)
            .padding(vertical = 2.dp),
    ) {
        for (tab in Screen.entries) {
            val active = state.screen == tab
            val rowShape = RoundedCornerShape(3.dp)
            Row(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp, vertical = 1.dp)
                    .clip(rowShape)
                    .background(if (active) Palette.AccentWash else Color.Transparent)
                    .clickable { onSelect(tab) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(3.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(if (active) chromeBrush(horizontal = false) else androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)))
                )
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    Text(
                        tab.railCode,
                        fontSize = 8.sp,
                        lineHeight = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.4.sp,
                        color = if (active) Palette.TextPrimary else Palette.TextFaint,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}
