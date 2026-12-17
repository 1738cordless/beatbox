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
import com.beatbox.app.model.ROWS
import com.beatbox.app.model.SoundParams

/**
 * SOUND: chrome sound editor for the row under the Beat cursor.
 *
 * Left: the instrument card (track identity on a chrome plate, loaded sound
 * name, current key and a short "this track only" explanation).
 * Right: the seven per-track parameters with real fill bars from
 * soundParamFraction, value text from soundParamValueText, and an accent wash
 * plus bright edge on the parameter under the sound cursor.
 */
@Composable
fun SoundScreen(state: UiState) {
    val row = state.cursor.row.coerceIn(0, ROWS - 1)
    val labels = labelsFor(state)
    val label = labels.getOrElse(row) { "ROW ${row + 1}" }
    val projectRows = state.project.rows
    val soundId = projectRows.getOrNull(row)?.soundId
    val soundName = state.library.firstOrNull { it.id == soundId }?.name ?: label
    val params = projectRows.getOrNull(row)?.params ?: SoundParams()
    val cursor = state.soundCursor

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "SOUND EDITOR",
            tag = "ROW ${row + 1} OF $ROWS",
            trailing = {
                Text(
                    "KEY & TONE · THIS TRACK ONLY",
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.1.sp,
                    color = Palette.Accent,
                    maxLines = 1,
                    softWrap = false,
                )
            },
        )
        Spacer(Modifier.height(4.dp))

        Row(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Left: instrument identity card.
            ChromePanel(
                modifier = Modifier.width(176.dp).fillMaxHeight(),
                padding = PaddingValues(10.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    SectionLabel("INSTRUMENT")
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(chromeBrush())
                            .padding(horizontal = 8.dp, vertical = 7.dp),
                    ) {
                        Text(
                            label,
                            fontSize = 22.sp,
                            lineHeight = 25.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.6.sp,
                            color = Palette.OnChrome,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        soundName,
                        fontSize = 10.5.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Palette.TextMuted,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(8.dp))
                    InfoChip(
                        label = "KEY",
                        value = soundParamValueText(params, 0),
                        highlighted = true,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Applies to this track only",
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Palette.TextFaint,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Follows the track in every pattern",
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        color = Palette.TextFaint,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "Y saves preset · L2+Y loads preset",
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        color = Palette.TextFaint,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Right: seven parameter rows.
            ChromePanel(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                padding = PaddingValues(6.dp),
            ) {
                Column(
                    Modifier.fillMaxSize(),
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
    }
}

@Composable
private fun SoundParamRow(
    index: Int,
    params: SoundParams,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(6.dp)
    Row(
        modifier
            .clip(shape)
            .background(if (selected) Palette.AccentWash else Color.Transparent)
            .border(
                width = 1.5.dp,
                color = if (selected) Palette.AccentBright else Color.Transparent,
                shape = shape,
            )
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            SOUND_PARAM_LABELS.getOrElse(index) { "" },
            modifier = Modifier.width(62.dp),
            fontSize = 10.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 0.8.sp,
            color = if (selected) Palette.Accent else Palette.TextMuted,
            maxLines = 1,
            softWrap = false,
        )
        ChromeMeterBar(
            fraction = soundParamFraction(params, index),
            modifier = Modifier.weight(1f),
            height = 9.dp,
            track = Palette.PanelHigh,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            soundParamValueText(params, index),
            modifier = Modifier.width(78.dp),
            textAlign = TextAlign.End,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            color = Palette.TextPrimary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
