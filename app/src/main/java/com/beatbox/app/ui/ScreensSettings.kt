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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * SETTINGS — accent colour swatches on the left, general actions on the right.
 * The interface is always black and white; the accent is the one colour the
 * user controls. Controller: ▲▼ moves between the accent row and the actions,
 * ◀▶ changes the accent, A applies / opens the focused action.
 */
@Composable
fun SettingsScreen(state: UiState) {
    val choices = AccentChoice.entries
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = "SETTINGS",
            tag = "BLACK & WHITE · ${state.accent.label.uppercase()} ACCENT",
        ) {
            Text(
                "v${com.beatbox.app.BuildConfig.VERSION_NAME}",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.weight(1f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // ---------------- Accent colour ----------------
            ChromePanel(
                modifier = Modifier.width(292.dp).fillMaxHeight(),
                padding = PaddingValues(10.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionLabel("ACCENT COLOUR")
                        Spacer(Modifier.weight(1f))
                        if (state.settingsCursor == 0) {
                            TagPill("EDITING", active = true)
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        "Colours selection, tabs and meters only. The rest stays black and white.",
                        fontSize = 9.5.sp,
                        lineHeight = 12.sp,
                        color = Palette.TextFaint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    val rows = (choices.size + 3) / 4
                    for (r in 0 until rows) {
                        Row(
                            Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (c in 0 until 4) {
                                val idx = r * 4 + c
                                if (idx < choices.size) {
                                    AccentSwatch(
                                        choice = choices[idx],
                                        selected = choices[idx] == state.accent,
                                        focused = state.settingsCursor == 0 && choices[idx] == state.accent,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                } else {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "◀ ▶ CHANGE COLOUR · A NEXT COLOUR",
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = 0.5.sp,
                        color = Palette.TextFaint,
                        maxLines = 1,
                    )
                }
            }

            // ---------------- General actions ----------------
            ChromePanel(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                padding = PaddingValues(6.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    SectionLabel("GENERAL", Modifier.padding(horizontal = 4.dp))
                    Spacer(Modifier.height(3.dp))
                    for ((i, title) in SETTINGS_ACTIONS.withIndex()) {
                        val row = i + 1
                        val focused = state.settingsCursor == row
                        val detail = when (row) {
                            SETTINGS_ACTION_FOLDER -> state.kitsFolderLabel.ifBlank { "Not chosen" }
                            SETTINGS_ACTION_RESCAN -> "Loads every .zip in that folder"
                            SETTINGS_ACTION_IMPORT_ZIP -> "Install a drum-kit archive"
                            SETTINGS_ACTION_STORAGE -> state.storageLabel
                            SETTINGS_ACTION_UPDATES -> state.updateBadge ?: "GitHub releases"
                            SETTINGS_ACTION_TOUR -> "Controller basics"
                            SETTINGS_ACTION_HELP -> "Full reference"
                            else -> ""
                        }
                        SettingsRow(
                            title = title,
                            detail = detail,
                            focused = focused,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AccentSwatch(
    choice: AccentChoice,
    selected: Boolean,
    focused: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(6.dp)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(shape)
                .background(choice.color)
                .border(
                    width = if (focused) 2.5.dp else 1.dp,
                    color = if (focused) Palette.PureWhite else Palette.LineStrong,
                    shape = shape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    Modifier
                        .width(10.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Palette.Bg)
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            choice.label,
            fontSize = 8.5.sp,
            lineHeight = 10.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) Palette.TextPrimary else Palette.TextFaint,
            maxLines = 1,
        )
    }
}

@Composable
private fun SettingsRow(title: String, detail: String, focused: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(5.dp)
    Row(
        modifier
            .clip(shape)
            .then(if (focused) Modifier.background(selectionBrush()) else Modifier)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            fontSize = 11.5.sp,
            lineHeight = 14.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            color = if (focused) Palette.OnChrome else Palette.TextPrimary,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            detail,
            modifier = Modifier.weight(1f),
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            fontFamily = FontFamily.Monospace,
            fontSize = 8.5.sp,
            lineHeight = 11.sp,
            color = if (focused) Palette.OnChrome.copy(alpha = 0.7f) else Palette.TextFaint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        if (focused) {
            Spacer(Modifier.width(6.dp))
            Text("▸", fontSize = 11.sp, color = Palette.OnChrome, maxLines = 1)
        }
    }
}
