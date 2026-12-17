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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.ROWS
import java.util.Locale

/**
 * MIXER: eight channel strips, one per row. Vertical gain fader (0..1.5),
 * gain and pan readouts, a real level meter from the engine's peak levels,
 * and MUTE / SOLO tags.
 */
@Composable
fun MixerScreen(state: UiState, levels: List<Float>) {
    val labels = labelsFor(state)
    val rows = state.project.rows
    val cursor = state.mixerCursor
    Row(Modifier.fillMaxSize()) {
        for (r in 0 until ROWS) {
            if (r > 0) {
                Box(
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .padding(vertical = 5.dp)
                        .background(Palette.Line)
                )
            }
            val rs = rows.getOrNull(r)
            MixerStrip(
                label = labels.getOrNull(r) ?: "ROW ${r + 1}",
                gain = rs?.gain ?: 0f,
                pan = rs?.pan ?: 0f,
                mute = rs?.mute ?: false,
                solo = rs?.solo ?: false,
                level = levels.getOrNull(r) ?: 0f,
                selected = r == cursor,
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

@Composable
private fun MixerStrip(
    label: String,
    gain: Float,
    pan: Float,
    mute: Boolean,
    solo: Boolean,
    level: Float,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier
            .padding(horizontal = 2.dp)
            .clip(shape)
            .background(if (selected) Palette.PanelRaised else Color.Transparent)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Palette.Accent else Color.Transparent,
                shape = shape,
            )
            .padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            label,
            fontSize = 8.5.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            color = if (selected) Palette.TextPrimary else Palette.TextMuted,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))

        // Vertical gain fader, 0..1.5 normalised onto the track.
        Box(
            Modifier.weight(1f).width(10.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(3.dp))
                    .background(Palette.Panel)
                    .border(1.dp, Palette.Line, RoundedCornerShape(3.dp))
            )
            val frac = if (gain.isFinite()) (gain / 1.5f).coerceIn(0f, 1f) else 0f
            if (frac > 0f) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(frac)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            when {
                                mute -> Palette.TextFaint
                                solo -> Palette.AccentBright
                                else -> Palette.Accent
                            }
                        )
                )
            }
        }
        Spacer(Modifier.height(3.dp))

        Text(
            String.format(Locale.US, "%.2f", gain),
            fontFamily = FontFamily.Monospace,
            fontSize = 9.sp,
            lineHeight = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (mute) Palette.TextFaint else Palette.TextPrimary,
            maxLines = 1,
        )
        Text(
            panText(pan),
            fontFamily = FontFamily.Monospace,
            fontSize = 8.5.sp,
            lineHeight = 10.sp,
            color = Palette.TextMuted,
            maxLines = 1,
        )
        Spacer(Modifier.height(3.dp))

        // Real peak meter from the engine levels flow.
        val lv = if (level.isFinite()) level else 0f
        MeterBar(
            fraction = (lv / 1.2f).coerceIn(0f, 1f),
            color = when {
                mute -> Palette.TextFaint
                lv > 1.0f -> Palette.AccentBright
                else -> Palette.Accent
            },
            track = Palette.Panel,
            modifier = Modifier.fillMaxWidth(),
            height = 4.dp,
        )
        Spacer(Modifier.height(3.dp))

        Row(
            Modifier.height(13.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (mute) Badge("MUTE", Palette.Danger, Palette.DangerWash)
            if (mute && solo) Spacer(Modifier.width(2.dp))
            if (solo) Badge("SOLO", Palette.AccentInk, Palette.Accent)
        }
    }
}
