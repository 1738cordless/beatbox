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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.MAX_NAME_LENGTH
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Overlay host. Every Overlay subtype renders inside the same raised panel on
 * a dimmed scrim; screens behind stay visible but out of focus.
 */
@Composable
fun OverlayHost(overlay: Overlay, state: UiState) {
    if (overlay is Overlay.Drawer) {
        DrawerHost(overlay, state)
        return
    }
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Scrim)
            .safeDrawingPadding()
            .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(Palette.PanelRaised)
                .border(1.dp, Palette.LineStrong, shape)
        ) {
            Column(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(chromeBrush()))
            Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            when (overlay) {
                is Overlay.Menu -> MenuOverlay(overlay, state)
                is Overlay.RowMenu -> RowMenuOverlay(overlay, state)
                is Overlay.Projects -> ProjectsOverlay(overlay)
                is Overlay.Presets -> PresetsOverlay(overlay, state)
                is Overlay.Confirm -> ConfirmOverlay(overlay)
                is Overlay.NameEditor -> NameEditorOverlay(overlay)
                is Overlay.Message -> MessageOverlay(overlay)
                is Overlay.Storage -> StorageOverlay(overlay)
                is Overlay.Update -> UpdateOverlay(overlay)
                is Overlay.Drawer -> Unit
            }
            }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Tab drawer: opened by SELECT. Two columns — screens on the left, project and
// library actions on the right.
// ---------------------------------------------------------------------------

@Composable
private fun DrawerHost(overlay: Overlay.Drawer, state: UiState) {
    val shape = RoundedCornerShape(8.dp)
    val items = drawerItems(state.theme)
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Scrim)
            .safeDrawingPadding()
            .padding(8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Column(
            Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth(0.62f)
                .fillMaxHeight()
                .clip(shape)
                .background(Palette.PanelRaised)
                .border(1.dp, Palette.LineStrong, shape),
        ) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(chromeBrush()))
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 7.dp), verticalAlignment = Alignment.Bottom) {
                Text("TABS", style = TitleStyle.copy(fontSize = 15.sp), maxLines = 1)
                Spacer(Modifier.width(8.dp))
                Text(
                    "SELECT OR BACK CLOSES · X SWITCHES FINISH",
                    fontSize = 8.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                    color = Palette.TextFaint,
                    maxLines = 1,
                )
            }
            Spacer(Modifier.height(5.dp))
            Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)) {
                // Left column: the seven screens.
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Text("SCREENS", style = MicroStyle, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
                    for (i in 0 until DRAWER_SCREEN_COUNT) {
                        val item = items.getOrNull(i) ?: continue
                        DrawerRow(
                            title = drawerItemText(item, state.theme),
                            subtitle = drawerItemSubtitle(item, state.theme),
                            selected = overlay.index == i,
                            active = item.screen == state.screen,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                // Right column: project + library actions.
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Text("PROJECT & LIBRARY", style = MicroStyle, modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
                    for (i in DRAWER_SCREEN_COUNT until items.size) {
                        val item = items[i]
                        DrawerRow(
                            title = drawerItemText(item, state.theme),
                            subtitle = drawerItemSubtitle(item, state.theme),
                            selected = overlay.index == i,
                            active = false,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        )
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
        }
    }
}

@Composable
private fun DrawerRow(title: String, subtitle: String, selected: Boolean, active: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        modifier
            .padding(vertical = 1.dp)
            .clip(shape)
            .background(
                when {
                    selected -> Palette.AccentWash
                    active -> Palette.AccentWash.copy(alpha = Palette.AccentWash.alpha * 0.6f)
                    else -> Color.Transparent
                }
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = when {
                    selected -> Palette.AccentBright
                    active -> Palette.LineStrong
                    else -> Color.Transparent
                },
                shape = shape,
            )
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .then(if (active) Modifier.background(chromeBrush(horizontal = false)) else Modifier)
        )
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 11.5.sp,
                lineHeight = 13.sp,
                fontWeight = if (selected || active) FontWeight.Bold else FontWeight.Medium,
                color = if (selected || active) Palette.TextPrimary else Palette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                fontSize = 8.sp,
                lineHeight = 10.sp,
                color = Palette.TextFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (active) {
            Text("NOW", fontSize = 7.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp, color = Palette.Accent, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------------------
// Shared overlay building blocks
// ---------------------------------------------------------------------------

@Composable
private fun OverlayTitle(text: String, trailing: String? = null, trailingColor: Color = Palette.TextMuted, color: Color = Palette.TextPrimary) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(text, style = TitleStyle.copy(fontSize = 15.sp, color = color), maxLines = 1)
        if (trailing != null) {
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Text(
                trailing,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.1.sp,
                color = trailingColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MenuRow(
    selected: Boolean,
    text: String,
    trailing: String? = null,
    trailingColor: Color = Palette.TextFaint,
) {
    val shape = RoundedCornerShape(4.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(shape)
            .background(if (selected) Palette.PanelHigh else Color.Transparent)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Palette.Accent else Color.Transparent,
                shape = shape,
            )
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected) "▸" else " ",
            modifier = Modifier.width(13.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Palette.Accent,
            maxLines = 1,
        )
        Text(
            text,
            modifier = Modifier.weight(1f),
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Palette.TextPrimary else Palette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                trailing,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                color = trailingColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ScrollHint(text: String) {
    Text(
        text,
        fontSize = 9.5.sp,
        color = Palette.TextFaint,
        modifier = Modifier.padding(start = 22.dp, top = 1.dp, bottom = 1.dp),
        maxLines = 1,
    )
}

// ---------------------------------------------------------------------------
// Menu (project menu)
// ---------------------------------------------------------------------------

@Composable
private fun MenuOverlay(overlay: Overlay.Menu, state: UiState) {
    val window = 6
    val n = MENU_ITEMS.size
    val start = (overlay.index - window / 2).coerceIn(0, (n - window).coerceAtLeast(0))
    val end = (start + window).coerceAtMost(n)
    val badge = state.updateBadge
    Column(Modifier.fillMaxWidth()) {
        OverlayTitle(
            text = "PROJECT",
            trailing = (state.project.name ?: "UNSAVED") + if (state.dirty) " · EDITED" else "",
            trailingColor = if (state.dirty) Palette.Accent else Palette.TextMuted,
        )
        Spacer(Modifier.height(4.dp))
        if (start > 0) ScrollHint("▲ $start more")
        for (i in start until end) {
            MenuRow(
                selected = i == overlay.index,
                text = MENU_ITEMS[i],
                trailing = menuTrailing(i, state),
                trailingColor = if (i == MENU_UPDATES && badge != null) Palette.Accent else Palette.TextFaint,
            )
        }
        if (end < n) ScrollHint("▼ ${n - end} more")
    }
}

private fun menuTrailing(index: Int, state: UiState): String? = when (index) {
    0 -> if (state.project.name != null) "\"${state.project.name}\"" else "name…"
    2 -> "load"
    4 -> "WAV · multi"
    5 -> "WAV"
    6 -> state.storageLabel
    7 -> state.updateBadge ?: "GitHub"
    8 -> {
        val e = state.engine
        if (e is EngineUi.Ready) "${e.status.sampleRate} Hz" else null
    }
    else -> null
}

// ---------------------------------------------------------------------------
// Row menu: Sound editor / Mute / Clear all hits / Close
// ---------------------------------------------------------------------------

@Composable
private fun RowMenuOverlay(overlay: Overlay.RowMenu, state: UiState) {
    val labels = labelsFor(state)
    val row = overlay.row.coerceIn(0, 7)
    val muted = state.project.rows.getOrNull(row)?.mute ?: false
    val items = listOf("Sound editor", if (muted) "Unmute row" else "Mute row", "Clear all hits", "Close")
    Column(Modifier.fillMaxWidth()) {
        OverlayTitle(text = "${labels.getOrNull(row) ?: "ROW"} ROW", trailing = "ROW ${row + 1} OF 8")
        Spacer(Modifier.height(5.dp))
        items.forEachIndexed { i, item ->
            MenuRow(selected = i == overlay.index, text = item)
        }
    }
}

// ---------------------------------------------------------------------------
// Projects
// ---------------------------------------------------------------------------

@Composable
private fun ProjectsOverlay(overlay: Overlay.Projects) {
    val items = overlay.items
    val n = items.size
    val window = 5
    val start = (overlay.index - window / 2).coerceIn(0, (n - window).coerceAtLeast(0))
    val end = (start + window).coerceAtMost(n)
    val fmt = remember { SimpleDateFormat("MMM d", Locale.US) }
    Column(Modifier.fillMaxWidth()) {
        OverlayTitle(text = "PROJECTS", trailing = "$n SAVED")
        Spacer(Modifier.height(5.dp))
        if (n == 0) {
            Text(
                "No projects saved yet.",
                modifier = Modifier.padding(vertical = 8.dp),
                style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp),
            )
        } else {
            if (start > 0) ScrollHint("▲ $start more")
            for (i in start until end) {
                val p = items[i]
                MenuRow(
                    selected = i == overlay.index,
                    text = p.name,
                    trailing = "${p.bpm.roundToInt()} BPM · ${fmt.format(Date(p.modifiedAt))}",
                )
            }
            if (end < n) ScrollHint("▼ ${n - end} more")
        }
    }
}

// ---------------------------------------------------------------------------
// Presets (per-row sound presets)
// ---------------------------------------------------------------------------

@Composable
private fun PresetsOverlay(overlay: Overlay.Presets, state: UiState) {
    val items = overlay.items
    val n = items.size
    val window = 5
    val start = (overlay.index - window / 2).coerceIn(0, (n - window).coerceAtLeast(0))
    val end = (start + window).coerceAtMost(n)
    val labels = labelsFor(state)
    val row = state.cursor.row.coerceIn(0, 7)
    val rowLabel = labels.getOrElse(row) { "ROW ${row + 1}" }
    Column(Modifier.fillMaxWidth()) {
        OverlayTitle(text = "PRESETS", trailing = "$n SAVED")
        Spacer(Modifier.height(5.dp))
        if (n == 0) {
            Text(
                "No presets saved yet.",
                modifier = Modifier.padding(vertical = 8.dp),
                style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp),
            )
        } else {
            if (start > 0) ScrollHint("▲ $start more")
            for (i in start until end) {
                MenuRow(selected = i == overlay.index, text = items[i])
            }
            if (end < n) ScrollHint("▼ ${n - end} more")
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Applies to $rowLabel row",
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = Palette.Accent,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// Confirm
// ---------------------------------------------------------------------------

@Composable
private fun ConfirmOverlay(overlay: Overlay.Confirm) {
    val confirmLabel = when (overlay.action) {
        ConfirmAction.NEW_PROJECT -> "Start new"
        ConfirmAction.SAVE_OVERWRITE -> "Overwrite"
        ConfirmAction.DELETE_PROJECT -> "Delete"
        ConfirmAction.DELETE_PRESET -> "Delete"
    }
    val danger = overlay.action == ConfirmAction.DELETE_PROJECT || overlay.action == ConfirmAction.DELETE_PRESET
    Column(Modifier.fillMaxWidth()) {
        OverlayTitle(text = overlay.title)
        Spacer(Modifier.height(7.dp))
        Text(overlay.message, style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.5.sp))
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ConfirmChip("Cancel", overlay.index == 0, danger = false, modifier = Modifier.weight(1f))
            ConfirmChip(confirmLabel, overlay.index == 1, danger = danger, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ConfirmChip(label: String, selected: Boolean, danger: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier
            .height(34.dp)
            .clip(shape)
            .background(if (selected) Palette.PanelHigh else Palette.Panel)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) (if (danger) Palette.Danger else Palette.Accent) else Palette.Line,
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = when {
                !selected -> Palette.TextMuted
                danger -> Palette.Danger
                else -> Palette.Accent
            },
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// Name editor (project / preset name)
// ---------------------------------------------------------------------------

@Composable
private fun NameEditorOverlay(overlay: Overlay.NameEditor) {
    val title = when (overlay.purpose) {
        NamePurpose.PROJECT -> "PROJECT NAME"
        NamePurpose.PRESET -> "PRESET NAME"
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(title, style = TitleStyle.copy(fontSize = 15.sp), maxLines = 1)
            Spacer(Modifier.weight(1f))
            Text(
                "${overlay.text.trim().length}/$MAX_NAME_LENGTH",
                fontFamily = FontFamily.Monospace,
                fontSize = 9.5.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(6.dp))
        val boxShape = RoundedCornerShape(5.dp)
        Box(
            Modifier
                .fillMaxWidth()
                .height(32.dp)
                .clip(boxShape)
                .background(Palette.Bg)
                .border(1.dp, Palette.LineStrong, boxShape)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val shown = overlay.text.trimStart()
                Text(
                    shown.ifEmpty { " " },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.4.sp,
                    color = if (shown.isEmpty()) Color.Transparent else Palette.TextPrimary,
                    maxLines = 1,
                )
                Box(
                    Modifier
                        .width(8.dp)
                        .height(18.dp)
                        .background(Palette.Accent)
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            NAME_CHARS.forEachIndexed { r, rowChars ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    rowChars.forEachIndexed { c, ch ->
                        val selected = overlay.row == r && overlay.col == c
                        val shape = RoundedCornerShape(4.dp)
                        Box(
                            Modifier
                                .weight(1f)
                                .height(25.dp)
                                .clip(shape)
                                .background(if (selected) Palette.Accent else Palette.Panel)
                                .border(
                                    width = if (selected) 0.dp else 1.dp,
                                    color = if (selected) Palette.Accent else Palette.Line,
                                    shape = shape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (ch == ' ') "␣" else ch.toString(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Palette.AccentInk else Palette.TextPrimary,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Message (info / error, e.g. export result, controls help, engine status)
// ---------------------------------------------------------------------------

@Composable
private fun MessageOverlay(overlay: Overlay.Message) {
    val error = overlay.tone == MessageTone.ERROR
    val mono = overlay.title == "Exported WAV"
    val compact = overlay.lines.size > 8
    val bodySize = if (compact) 11.sp else 13.sp
    val bodyLine = if (compact) 14.5.sp else 19.sp
    val lineGap = if (compact) 2.dp else 4.dp
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (error) {
                Box(
                    Modifier
                        .width(3.dp)
                        .height(15.dp)
                        .clip(RoundedCornerShape(1.5.dp))
                        .background(Palette.Danger)
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(
                overlay.title,
                style = TitleStyle.copy(fontSize = 15.sp, color = if (error) Palette.Danger else Palette.TextPrimary),
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (error) {
                Spacer(Modifier.width(8.dp))
                Badge("ERROR", Palette.Danger, Palette.DangerWash)
            }
        }
        Spacer(Modifier.height(7.dp))
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
        ) {
            overlay.lines.forEachIndexed { i, line ->
                Text(
                    line,
                    style = BodyStyle.copy(
                        fontSize = if (i == 0 && mono) 11.5.sp else bodySize,
                        lineHeight = if (i == 0 && mono) 16.sp else bodyLine,
                        fontFamily = if (i == 0 && mono) FontFamily.Monospace else null,
                        color = if (i == 0 && !compact) Palette.TextPrimary else Palette.TextMuted,
                    ),
                )
                if (i < overlay.lines.size - 1) Spacer(Modifier.height(lineGap))
            }
        }
        Spacer(Modifier.height(9.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            KeyCap("A")
            Spacer(Modifier.width(6.dp))
            Text("Close", style = HintLabelStyle, maxLines = 1)
        }
    }
}

// ---------------------------------------------------------------------------
// Storage location
// ---------------------------------------------------------------------------

@Composable
private fun StorageOverlay(overlay: Overlay.Storage) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text("STORAGE LOCATION", style = TitleStyle.copy(fontSize = 15.sp), maxLines = 1)
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Text(
                "PROJECTS · SOUNDS · EXPORTS",
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.1.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(
            "Choose where Beatbox keeps your projects, imported sounds and exports. Existing files are copied across when you switch.",
            style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp),
        )
        Spacer(Modifier.height(7.dp))
        if (overlay.options.isEmpty()) {
            Text(
                "No storage options available.",
                style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp),
            )
        } else {
            overlay.options.forEachIndexed { i, opt ->
                StorageRow(selected = i == overlay.index, opt = opt)
            }
        }
    }
}

@Composable
private fun StorageRow(selected: Boolean, opt: StorageOption) {
    val shape = RoundedCornerShape(5.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 1.5.dp)
            .clip(shape)
            .background(if (selected) Palette.PanelHigh else Color.Transparent)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Palette.Accent else Color.Transparent,
                shape = shape,
            )
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected) "▸" else " ",
            modifier = Modifier.width(13.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = Palette.Accent,
            maxLines = 1,
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    opt.label,
                    fontSize = 12.5.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) Palette.TextPrimary else Palette.TextMuted,
                    maxLines = 1,
                )
                if (opt.active) {
                    Spacer(Modifier.width(7.dp))
                    Badge("ACTIVE", Palette.Accent, Palette.AccentWash)
                }
            }
            Text(
                opt.detail,
                fontSize = 10.sp,
                color = Palette.TextFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Update checker
// ---------------------------------------------------------------------------

private fun formatBytes(b: Long): String = when {
    b >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
    b >= 1024 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
    else -> "$b B"
}

@Composable
private fun UpdateOverlay(overlay: Overlay.Update) {
    val st = overlay.state
    val failed = st is UpdateUi.Failed
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text(
                "UPDATES",
                style = TitleStyle.copy(fontSize = 15.sp, color = if (failed) Palette.Danger else Palette.TextPrimary),
                maxLines = 1,
            )
            Spacer(Modifier.weight(1f))
            Spacer(Modifier.width(10.dp))
            Text(
                "BEATBOX · GITHUB RELEASES",
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.1.sp,
                color = Palette.TextFaint,
                maxLines = 1,
            )
        }
        Spacer(Modifier.height(8.dp))
        when (st) {
            UpdateUi.Checking -> Text(
                "Checking GitHub for a newer release…",
                style = BodyStyle.copy(color = Palette.TextMuted),
            )
            is UpdateUi.UpToDate -> {
                Text("Beatbox ${st.version} is up to date.", style = BodyStyle)
                Spacer(Modifier.height(4.dp))
                Text(
                    "You are running the latest published release.",
                    style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp),
                )
            }
            UpdateUi.NoReleases -> {
                Text("No published releases found yet.", style = BodyStyle)
                Spacer(Modifier.height(4.dp))
                Text(
                    "When a release is published on github.com/1738cordless/beatbox it will appear here.",
                    style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp),
                )
            }
            is UpdateUi.Available -> {
                Text("Version ${st.version} is available", style = BodyStyle.copy(fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.height(4.dp))
                val size = if (st.sizeBytes > 0) " · ${formatBytes(st.sizeBytes)}" else ""
                Text(
                    "Installed ${st.currentVersion}$size",
                    style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp),
                )
                val notes = st.notes.trim()
                if (notes.isNotEmpty()) {
                    Spacer(Modifier.height(7.dp))
                    Text(
                        notes.take(320),
                        style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 11.5.sp, lineHeight = 16.sp),
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(7.dp))
                Text(
                    "The download is checked for the right package and signing key before Android offers to install it.",
                    style = BodyStyle.copy(color = Palette.TextFaint, fontSize = 11.sp),
                )
            }
            is UpdateUi.Downloading -> {
                Text("Downloading ${st.version}…", style = BodyStyle)
                Spacer(Modifier.height(8.dp))
                val frac = if (st.totalBytes > 0) (st.doneBytes.toFloat() / st.totalBytes).coerceIn(0f, 1f) else 0f
                MeterBar(
                    fraction = frac,
                    color = Palette.Accent,
                    track = Palette.Panel,
                    modifier = Modifier.fillMaxWidth(),
                    height = 8.dp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (st.totalBytes > 0) "${formatBytes(st.doneBytes)} of ${formatBytes(st.totalBytes)}" else "${formatBytes(st.doneBytes)} downloaded",
                    style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace),
                )
            }
            is UpdateUi.Ready -> {
                Text("Beatbox ${st.version} is ready to install.", style = BodyStyle)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Android's installer will ask you to confirm. Your beats and settings stay untouched.",
                    style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp),
                )
            }
            is UpdateUi.Failed -> {
                Text(st.message, style = BodyStyle)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Check your connection and try again from the project menu.",
                    style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp),
                )
            }
        }
    }
}
