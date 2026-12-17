@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.beatbox.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.BuildConfig
import java.util.Locale
import kotlin.math.roundToInt

// ===========================================================================
// Beatbox 2.2.0 — machined black-chrome shell.
//
// TopBar: steel header plate with chrome-gradient wordmark, transport, step/bar
// readout, a flexible context readout, pattern/mode pills and two digital
// TEMPO / SWING value chips (the focused chip fills with chrome and switches
// to OnChrome ink). A chrome bead closes the header.
//
// TabRail: left-hand ChromePanel of seven glyph tabs; the active tab is filled
// with chromeBrush() and switches to OnChrome ink, inactive tabs stay quiet.
//
// HintBar / ToastBanner / EngineGate: ChromePanels using the shared chrome kit.
// Every colour is read live from Palette so both finishes work automatically.
// ===========================================================================

private val RAIL_TAB_SHAPE = RoundedCornerShape(5.dp)

/** Slim vertical chrome bead that separates header clusters. */
@Composable
private fun MetalRule(height: Int = 16, modifier: Modifier = Modifier) {
    Box(
        modifier
            .width(1.dp)
            .height(height.dp)
            .clip(RoundedCornerShape(0.5.dp))
            .background(chromeBrush(horizontal = false))
    )
}

// ---------------------------------------------------------------------------
// Top bar
// ---------------------------------------------------------------------------

@Composable
fun TopBar(state: UiState, playhead: Int, bar: Int) {
    val playing = state.playing
    val focus = state.cursor.focus
    val plateShape = RoundedCornerShape(6.dp)

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(plateShape)
                .background(Palette.PanelRaised)
                .border(1.dp, Palette.Line, plateShape)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // ---- brand ----
            Text(
                "BEATBOX",
                style = TextStyle(
                    brush = chromeTextBrush(),
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.6.sp,
                    fontSize = 13.sp,
                ),
                maxLines = 1,
            )
            Spacer(Modifier.width(5.dp))
            Text(
                "v" + BuildConfig.VERSION_NAME,
                style = MonoStyle.copy(fontSize = 7.5.sp, letterSpacing = 0.2.sp, color = Palette.TextFaint),
                maxLines = 1,
            )

            Spacer(Modifier.width(8.dp))
            MetalRule()
            Spacer(Modifier.width(8.dp))

            // ---- transport ----
            GlyphIcon(
                glyph = if (playing) Glyph.PLAY else Glyph.STOP,
                size = 11.dp,
                tint = if (playing) Palette.AccentBright else Palette.TextMuted,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                if (playing) "PLAYING" else "STOPPED",
                fontSize = 8.5.sp,
                lineHeight = 10.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = if (playing) Palette.Accent else Palette.TextMuted,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stepReadout(playing, playhead),
                style = MonoStyle.copy(
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp,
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
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.3.sp,
                        color = if (playing) Palette.TextPrimary else Palette.TextFaint,
                    ),
                    maxLines = 1,
                )
            }

            // ---- flexible context readout (fills the middle, end-aligned) ----
            val context = contextReadout(state)
            if (context.isEmpty()) {
                Spacer(Modifier.weight(1f))
            } else {
                Text(
                    context,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.2.sp,
                    color = Palette.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                )
            }

            // ---- pattern + mode pills ----
            Row(verticalAlignment = Alignment.CenterVertically) {
                TagPill("PAT ${patternLetter(state.patternIndex)}", active = state.dirty)
                if (state.dirty) {
                    Spacer(Modifier.width(3.dp))
                    Box(Modifier.size(5.dp).clip(CircleShape).background(Palette.Accent))
                }
            }
            Spacer(Modifier.width(4.dp))
            TagPill(if (state.songMode) "PLAYLIST" else "PATTERN", active = state.songMode)
            Spacer(Modifier.width(6.dp))

            // ---- digital value chips ----
            ValueChip(label = "TEMPO", value = "${state.project.bpm.roundToInt()} BPM", focused = focus == Focus.TEMPO)
            Spacer(Modifier.width(4.dp))
            ValueChip(label = "SWING", value = "${state.project.swing.roundToInt()}%", focused = focus == Focus.SWING)
        }
        Spacer(Modifier.height(1.dp))
        ChromePlate(height = 3.dp)
    }
}

private fun stepReadout(playing: Boolean, playhead: Int): String =
    if (playing && playhead >= 0) "STEP ${pad2(playhead + 1)}/16" else "STEP --/16"

private fun barReadout(playing: Boolean, bar: Int, loopBars: Int): String {
    val len = loopBars.coerceAtLeast(1)
    return if (playing && bar >= 0) "BAR ${pad2(bar + 1)}/${pad2(len)}" else "BAR --/${pad2(len)}"
}

/** Context line for the current screen and cursor, or "" when an overlay covers the work. */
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
                    "$label ${pad2(c.step + 1)} · VEL $pct% · KEY ${signedText(hit.semis)} st"
                }
            }
        }
        Screen.PADS -> if (state.padBank == PAD_BANK_B) "BANK B · LIBRARY SOUNDS" else "BANK A · TRACK PADS"
        Screen.SOUND -> {
            val pName = SOUND_PARAM_LABELS.getOrElse(state.soundCursor) { "" }
            "$label · PARAM ${state.soundCursor + 1}/$SOUND_PARAM_COUNT · $pName"
        }
        Screen.PIANO -> {
            val pc = state.pianoCursor
            val inst = labels.getOrElse(state.rollRow) { "808" }
            "PIANO ROLL · $inst · STEP ${pad2(pc.step + 1)} · ${signedText(pc.semis)} st ${semitoneName(pc.semis)}"
        }
        Screen.SONG -> {
            val slot = state.songCursor.coerceAtLeast(0)
            val pat = state.project.song.getOrNull(slot) ?: -1
            "BAR ${pad2(slot + 1)} · " + if (pat >= 0) "PATTERN ${patternLetter(pat)}" else "EMPTY"
        }
        Screen.MIXER -> {
            val mLabel = labels.getOrElse(state.mixerCursor) { "ROW ${state.mixerCursor + 1}" }
            val rs = state.project.rows.getOrNull(state.mixerCursor)
            "$mLabel · ${panText(rs?.pan ?: 0f)}" + if (rs?.mute == true) " · MUTED" else ""
        }
        Screen.KIT -> {
            val kit = state.kits.getOrNull(state.kitIndex)?.name ?: "KIT"
            "KIT $kit · ASSIGN TO $label"
        }
        Screen.SETTINGS -> if (state.settingsCursor == 0) {
            "ACCENT ${state.accent.label.uppercase(Locale.US)} · ◀▶ CHANGE"
        } else {
            SETTINGS_ACTIONS.getOrElse(state.settingsCursor - 1) { "SETTINGS" }
        }
    }
}

/** Digital readout chip. Focused chips fill with chrome, switch to OnChrome ink and grow slightly. */
@Composable
private fun ValueChip(label: String, value: String, focused: Boolean) {
    val shape = RoundedCornerShape(5.dp)
    Column(
        Modifier
            .clip(shape)
            .then(
                if (focused) {
                    Modifier.background(selectionBrush())
                } else {
                    Modifier.background(Palette.Panel)
                }
            )
            .border(
                width = if (focused) 1.5.dp else 1.dp,
                color = if (focused) Palette.AccentBright else Palette.Line,
                shape = shape,
            )
            .padding(horizontal = 8.dp, vertical = if (focused) 3.dp else 3.dp),
    ) {
        Text(
            label,
            fontSize = 7.sp,
            lineHeight = 9.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = if (focused) Palette.OnChrome.copy(alpha = 0.7f) else Palette.TextFaint,
            maxLines = 1,
        )
        Text(
            value,
            style = MonoStyle.copy(
                fontSize = if (focused) 12.sp else 11.sp,
                lineHeight = 13.sp,
                fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
                letterSpacing = 0.2.sp,
                color = if (focused) Palette.OnChrome else Palette.TextPrimary,
            ),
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
    ChromePanel(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(6.dp),
        padding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                hints.forEach { hint -> HintItem(hint) }
            }
            Spacer(Modifier.width(8.dp))
            EnginePill(state.engine)
        }
    }
}

@Composable
private fun HintItem(hint: Hint) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        hint.keys.forEach { key ->
            KeyCap(key, accent = false)
            Spacer(Modifier.width(3.dp))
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
        style = MonoStyle.copy(fontSize = 8.5.sp, letterSpacing = 0.4.sp, color = color),
        maxLines = 1,
        overflow = TextOverflow.Clip,
        textAlign = TextAlign.End,
    )
}

// ---------------------------------------------------------------------------
// Toast banner (drawn on top of overlays, above the hint bar).
// ---------------------------------------------------------------------------

@Composable
fun ToastBanner(message: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .padding(start = 24.dp, end = 24.dp, bottom = 52.dp)
            .widthIn(max = 520.dp),
    ) {
        ChromePanel(
            shape = RoundedCornerShape(50),
            raised = true,
            padding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
        ) {
            Text(
                message,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Palette.TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Engine gate: dims the screens while audio is not ready and surfaces errors.
// ---------------------------------------------------------------------------

@Composable
fun EngineGate(engine: EngineUi) {
    if (engine is EngineUi.Ready) return
    Box(
        Modifier.fillMaxSize().background(Palette.GateScrim),
        contentAlignment = Alignment.Center,
    ) {
        ChromePanel(
            modifier = Modifier.widthIn(max = 440.dp),
            shape = RoundedCornerShape(10.dp),
            raised = true,
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                if (engine is EngineUi.Error) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .background(Palette.Danger)
                    )
                } else {
                    ChromePlate(height = 3.dp)
                }
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    when (engine) {
                        is EngineUi.Loading -> {
                            Text(
                                "STARTING",
                                style = TextStyle(
                                    brush = chromeTextBrush(),
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 2.4.sp,
                                    fontSize = 14.sp,
                                ),
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                "Preparing the audio engine and sounds…",
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = Palette.TextMuted,
                                textAlign = TextAlign.Center,
                            )
                        }
                        is EngineUi.Reconnecting -> {
                            Text(
                                "RECONNECTING",
                                style = TextStyle(
                                    color = Palette.Accent,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 2.4.sp,
                                    fontSize = 14.sp,
                                ),
                                maxLines = 1,
                            )
                            Spacer(Modifier.height(5.dp))
                            Text(
                                "Waiting for the audio device. Press A to retry.",
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                                color = Palette.TextMuted,
                                textAlign = TextAlign.Center,
                            )
                        }
                        is EngineUi.Error -> {
                            Text(
                                "AUDIO ERROR",
                                style = TextStyle(
                                    color = Palette.Danger,
                                    fontWeight = FontWeight.Black,
                                    letterSpacing = 2.4.sp,
                                    fontSize = 14.sp,
                                ),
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
                            Spacer(Modifier.height(10.dp))
                            val retryShape = RoundedCornerShape(5.dp)
                            Row(
                                Modifier
                                    .clip(retryShape)
                                    .background(Palette.PanelHigh)
                                    .border(1.dp, Palette.Line, retryShape)
                                    .padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                KeyCap("A")
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Retry audio",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.4.sp,
                                    color = Palette.Accent,
                                    maxLines = 1,
                                )
                            }
                            Spacer(Modifier.height(7.dp))
                            Text(
                                "CODE ${engine.code}",
                                style = MonoStyle.copy(fontSize = 8.5.sp, letterSpacing = 0.6.sp, color = Palette.TextFaint),
                                maxLines = 1,
                            )
                        }
                        is EngineUi.Ready -> Unit
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Tab rail: always-visible left navigation strip. Touch or selectScreen().
// ---------------------------------------------------------------------------

private data class RailTab(val screen: Screen, val glyph: Glyph, val label: String)

private val RAIL_TABS: List<RailTab> = listOf(
    RailTab(Screen.BEAT, Glyph.BEAT, "BEAT"),
    RailTab(Screen.PADS, Glyph.PADS, "PADS"),
    RailTab(Screen.SOUND, Glyph.SOUND, "SOUND"),
    RailTab(Screen.PIANO, Glyph.ROLL, "ROLL"),
    RailTab(Screen.SONG, Glyph.PLAYLIST, "PLAY"),
    RailTab(Screen.MIXER, Glyph.MIXER, "MIX"),
    RailTab(Screen.KIT, Glyph.KIT, "KIT"),
    RailTab(Screen.SETTINGS, Glyph.SETTINGS, "SET"),
)

@Composable
fun TabRail(state: UiState, onSelect: (Screen) -> Unit) {
    ChromePanel(
        modifier = Modifier.width(60.dp).fillMaxHeight(),
        shape = RoundedCornerShape(8.dp),
        padding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
    ) {
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (tab in RAIL_TABS) {
                RailTabItem(
                    tab = tab,
                    active = state.screen == tab.screen,
                    onClick = { onSelect(tab.screen) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RailTabItem(
    tab: RailTab,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RAIL_TAB_SHAPE
    val tint = if (active) Palette.OnChrome else Palette.TextMuted
    Box(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .then(if (active) Modifier.background(selectionBrush()) else Modifier)
            .then(if (active) Modifier.border(1.dp, Palette.ChromeLo, shape) else Modifier)
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            GlyphIcon(tab.glyph, size = 18.dp, tint = tint)
            Spacer(Modifier.height(2.dp))
            Text(
                tab.label,
                fontSize = 7.sp,
                lineHeight = 8.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                letterSpacing = 0.4.sp,
                color = if (active) Palette.OnChrome else Palette.TextMuted,
                maxLines = 1,
            )
        }
    }
}
