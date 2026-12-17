package com.beatbox.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.ROWS
import com.beatbox.app.model.SoundParams

/**
 * SOUND: seven sound-editor parameters for the row under the Beat cursor.
 * Real fill bars from soundParamFraction, value text from soundParamValueText,
 * amber outline on the parameter under the sound cursor.
 */
@Composable
fun SoundScreen(state: UiState) {
    val row = state.cursor.row.coerceIn(0, ROWS - 1)
    val labels = labelsFor(state)
    val label = labels.getOrElse(row) { "ROW ${row + 1}" }
    val params = state.project.rows.getOrNull(row)?.params ?: SoundParams()
    val cursor = state.soundCursor

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().height(24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = Palette.TextPrimary,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "ROW ${row + 1} OF $ROWS",
                fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "KEY & TONE · THIS TRACK ONLY",
                fontSize = 8.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.1.sp,
                color = Palette.Accent,
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                KeyCap("X")
                Spacer(Modifier.width(4.dp))
                Text(
                    "PREVIEW SOUND",
                    fontSize = 8.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.1.sp,
                    color = Palette.TextFaint,
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        val panelShape = RoundedCornerShape(6.dp)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(panelShape)
                .background(Palette.Panel)
                .border(1.dp, Palette.Line, panelShape)
                .padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (i in 0 until SOUND_PARAM_COUNT) {
                SoundParamRow(
                    index = i,
                    params = params,
                    selected = i == cursor,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun SoundParamRow(index: Int, params: SoundParams, selected: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier
            .clip(shape)
            .background(if (selected) Palette.PanelRaised else Color.Transparent)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Palette.Accent else Color.Transparent,
                shape = shape,
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            SOUND_PARAM_LABELS.getOrElse(index) { "" },
            modifier = Modifier.width(64.dp),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp,
            color = if (selected) Palette.Accent else Palette.TextMuted,
            maxLines = 1,
        )
        MeterBar(
            fraction = soundParamFraction(params, index),
            color = if (selected) Palette.Accent else Palette.TextMuted,
            track = Palette.PanelHigh,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
            height = 5.dp,
        )
        Text(
            soundParamValueText(params, index),
            modifier = Modifier.width(72.dp),
            textAlign = TextAlign.End,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
            maxLines = 1,
        )
    }
}
