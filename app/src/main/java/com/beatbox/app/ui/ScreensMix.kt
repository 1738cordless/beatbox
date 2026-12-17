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
import androidx.compose.foundation.layout.offset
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
import com.beatbox.app.model.ROWS
import java.util.Locale

/** Half travel (in dp) of the pan indicator thumb inside its 34dp track. */
private val PAN_TRAVEL = 12.dp

/**
 * MIXER, v2.2 chrome finish: one row per track with a gain bar (0..1.5), gain
 * and pan readouts, MUTE / SOLO badges and the engine's live peak meter. The
 * header carries the selected track's chips.
 */
@Composable
fun MixerScreen(state: UiState, levels: List<Float>) {
    val labels = labelsFor(state)
    val rows = state.project.rows
    val selectedRow = state.mixerCursor.coerceIn(0, ROWS - 1)
    val hdr = rows.getOrNull(selectedRow)
    val hdrGain = hdr?.gain ?: 0f
    val hdrPan = hdr?.pan ?: 0f

    Column(Modifier.fillMaxSize()) {
        // ---------------- 1) Header (24dp) ----------------
        ScreenHeader(
            title = "MIXER",
            tag = "8 TRACKS",
        ) {
            val selLabel = labels.getOrElse(selectedRow) { "ROW ${selectedRow + 1}" }
            Text(
                "${selectedRow + 1} · $selLabel  ${String.format(Locale.US, "%.2f", if (hdrGain.isFinite()) hdrGain else 0f)}  ${panText(hdrPan)}",
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                fontWeight = FontWeight.Medium,
                color = Palette.TextMuted,
                maxLines = 1,
                softWrap = false,
            )
        }
        Spacer(Modifier.height(5.dp))

        // ---------------- 2) Channel rows ----------------
        Column(
            Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (r in 0 until ROWS) {
                val rs = rows.getOrNull(r)
                MixerRow(
                    index = r,
                    label = labels.getOrElse(r) { "ROW ${r + 1}" },
                    gain = rs?.gain ?: 0f,
                    pan = rs?.pan ?: 0f,
                    mute = rs?.mute ?: false,
                    solo = rs?.solo ?: false,
                    level = levels.getOrElse(r) { 0f },
                    selected = r == selectedRow,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun MixerRow(
    index: Int,
    label: String,
    gain: Float,
    pan: Float,
    mute: Boolean,
    solo: Boolean,
    level: Float,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(5.dp)
    val gainSafe = if (gain.isFinite()) gain else 0f
    val panSafe = if (pan.isFinite()) pan.coerceIn(-1f, 1f) else 0f
    val levelSafe = if (level.isFinite()) level.coerceIn(0f, 1.2f) else 0f

    Row(
        modifier
            .clip(shape)
            .background(if (selected) Palette.AccentWash else Palette.Panel)
            .border(
                width = 1.5.dp,
                color = if (selected) Palette.AccentBright else Palette.Line.copy(alpha = 0.55f),
                shape = shape,
            )
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Track plate (number + short label).
        Text(
            "${index + 1} $label",
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.4.sp,
            color = if (mute) Palette.TextMuted else Palette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(92.dp),
        )
        Spacer(Modifier.width(6.dp))

        // Gain bar, 0..1.5 normalised onto the track.
        ChromeMeterBar(
            fraction = gainSafe / 1.5f,
            modifier = Modifier.weight(1f),
            height = 8.dp,
            track = Palette.PanelHigh,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            String.format(Locale.US, "%.2f", gainSafe),
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (mute) Palette.TextMuted else Palette.TextPrimary,
            maxLines = 1,
            modifier = Modifier.width(30.dp),
        )
        Spacer(Modifier.width(4.dp))

        // Pan mini indicator + readout.
        PanIndicator(panSafe, mute)
        Spacer(Modifier.width(4.dp))
        Text(
            panText(panSafe),
            fontFamily = FontFamily.Monospace,
            fontSize = 8.5.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Medium,
            color = when {
                mute -> Palette.TextMuted
                panSafe != 0f -> Palette.Accent
                else -> Palette.TextFaint
            },
            maxLines = 1,
            modifier = Modifier.width(40.dp),
        )

        // MUTE / SOLO badges in a fixed slot so meters stay aligned.
        Row(
            Modifier.width(58.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (mute) Badge("MUTE", Palette.Danger, Palette.DangerWash)
            if (mute && solo) Spacer(Modifier.width(3.dp))
            if (solo) Badge("SOLO", Palette.Accent, Palette.AccentWash)
        }
        Spacer(Modifier.width(6.dp))

        // Live level meter from the engine's peak levels.
        ChromeMeterBar(
            fraction = levelSafe / 1.2f,
            modifier = Modifier.width(56.dp),
            height = 6.dp,
            track = Palette.PanelHigh,
        )
    }
}

/** Small centered pan indicator: a thumb that slides left/right with the pan value. */
@Composable
private fun PanIndicator(pan: Float, muted: Boolean) {
    val shape = RoundedCornerShape(3.dp)
    val safePan = if (pan.isFinite()) pan.coerceIn(-1f, 1f) else 0f
    Box(
        Modifier
            .width(34.dp)
            .height(8.dp)
            .clip(shape)
            .background(Palette.PanelHigh),
    ) {
        // Center mark.
        Box(
            Modifier
                .align(Alignment.Center)
                .width(1.dp)
                .fillMaxHeight()
                .background(Palette.Line)
        )
        // Thumb.
        Box(
            Modifier
                .align(Alignment.Center)
                .offset(x = PAN_TRAVEL * safePan)
                .width(10.dp)
                .height(8.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(
                    when {
                        muted -> Palette.TextFaint
                        safePan == 0f -> Palette.TextMuted
                        else -> Palette.AccentBright
                    }
                )
        )
    }
}
