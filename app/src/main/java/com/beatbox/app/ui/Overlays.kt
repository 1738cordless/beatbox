package com.beatbox.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beatbox.app.model.MAX_NAME_LENGTH
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// ===========================================================================
// Beatbox 2.2.0 — chrome overlays.
//
// Every Overlay subtype is a pure view of UiState. Centre overlays sit in a
// raised ChromePanel with a chrome bar across the top; the tab drawer is a
// left-aligned full-height plate. Selected rows are filled with chromeBrush()
// and switch to OnChrome ink so selection survives both finishes and greyscale.
// ===========================================================================

@Composable
fun OverlayHost(overlay: Overlay, state: UiState) {
    if (overlay is Overlay.Drawer) {
        DrawerHost(overlay, state)
        return
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Scrim)
            .safeDrawingPadding()
            .padding(10.dp),
        contentAlignment = Alignment.Center,
    ) {
        ChromePanel(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            raised = true,
        ) {
            Column(Modifier.fillMaxWidth()) {
                ChromePlate(height = 3.dp)
                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp)) {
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
                        is Overlay.KitMenu -> KitMenuOverlay(overlay, state)
                        is Overlay.Drawer -> Unit
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Tab drawer: opened by SELECT. Left-aligned full-height plate with two
// columns — SCREENS on the left, PROJECT & LIBRARY actions on the right.
// ---------------------------------------------------------------------------

@Composable
private fun DrawerHost(overlay: Overlay.Drawer, state: UiState) {
    val items = DRAWER_ITEMS
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Palette.Scrim)
            .safeDrawingPadding()
            .padding(10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val panelWidth = minOf(maxWidth * 0.64f, 500.dp)
        ChromePanel(
            modifier = Modifier.width(panelWidth).fillMaxHeight(),
            shape = RoundedCornerShape(10.dp),
            raised = true,
        ) {
            Column(Modifier.fillMaxSize()) {
                ChromePlate(height = 3.dp)
                // Header: chrome title + micro hint.
                Row(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 7.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text("TABS", style = TitleStyle.copy(fontSize = 15.sp), maxLines = 1)
                    Spacer(Modifier.width(9.dp))
                    Text(
                        "SELECT OR BACK CLOSES · A OPENS · B CLOSES",
                        modifier = Modifier.weight(1f),
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        color = Palette.TextFaint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(5.dp))
                Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)) {
                    // Left column: the seven screens.
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        SectionLabel("SCREENS", modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
                        for (i in 0 until DRAWER_SCREEN_COUNT) {
                            val item = items.getOrNull(i) ?: continue
                            DrawerRow(
                                title = drawerItemText(item),
                                subtitle = drawerItemSubtitle(item),
                                selected = overlay.index == i,
                                active = item.screen == state.screen,
                                glyph = drawerScreenGlyph(item.screen),
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    // Right column: project + library actions.
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        SectionLabel("PROJECT & LIBRARY", modifier = Modifier.padding(start = 4.dp, bottom = 3.dp))
                        for (i in DRAWER_SCREEN_COUNT until items.size) {
                            val item = items[i]
                            DrawerRow(
                                title = drawerItemText(item),
                                subtitle = drawerItemSubtitle(item),
                                selected = overlay.index == i,
                                active = false,
                                modifier = Modifier.weight(1f).fillMaxWidth(),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                ChromeDivider(modifier = Modifier.padding(horizontal = 10.dp))
                Spacer(Modifier.height(4.dp))
                Text(
                    "▲▼ MOVE · ◀▶ COLUMN · A OPEN · B CLOSE",
                    modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 7.dp),
                    fontSize = 8.5.sp,
                    lineHeight = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    color = Palette.TextFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Small vector glyph shown beside each screen in the tab drawer. */
private fun drawerScreenGlyph(screen: Screen?): Glyph? = when (screen) {
    Screen.BEAT -> Glyph.BEAT
    Screen.PADS -> Glyph.PADS
    Screen.SOUND -> Glyph.SOUND
    Screen.PIANO -> Glyph.ROLL
    Screen.SONG -> Glyph.PLAYLIST
    Screen.MIXER -> Glyph.MIXER
    Screen.KIT -> Glyph.KIT
    Screen.SETTINGS -> Glyph.SETTINGS
    null -> null
}

@Composable
private fun DrawerRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    active: Boolean,
    modifier: Modifier = Modifier,
    glyph: Glyph? = null,
) {
    val shape = RoundedCornerShape(5.dp)
    Row(
        modifier
            .padding(vertical = 1.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(selectionBrush()) else Modifier.background(Color.Transparent))
            .padding(horizontal = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Active-screen marker strip.
        Box(
            Modifier
                .width(3.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .then(
                    when {
                        active && selected -> Modifier.background(Palette.OnChrome.copy(alpha = 0.6f))
                        active -> Modifier.background(chromeBrush(horizontal = false))
                        else -> Modifier
                    }
                )
        )
        Spacer(Modifier.width(6.dp))
        if (glyph != null) {
            GlyphIcon(
                glyph,
                size = 13.dp,
                tint = when {
                    selected -> Palette.OnChrome
                    active -> Palette.TextPrimary
                    else -> Palette.TextFaint
                },
            )
            Spacer(Modifier.width(5.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 11.5.sp,
                lineHeight = 13.sp,
                fontWeight = if (selected || active) FontWeight.Black else FontWeight.SemiBold,
                color = when {
                    selected -> Palette.OnChrome
                    active -> Palette.TextPrimary
                    else -> Palette.TextMuted
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                subtitle,
                fontSize = 8.sp,
                lineHeight = 10.sp,
                color = if (selected) Palette.OnChrome.copy(alpha = 0.75f) else Palette.TextFaint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (active) {
            Spacer(Modifier.width(4.dp))
            if (selected) {
                Badge("NOW", Palette.ChromeHi, Palette.OnChrome)
            } else {
                Badge("NOW", Palette.Accent, Palette.AccentWash)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Shared overlay building blocks
// ---------------------------------------------------------------------------

@Composable
private fun OverlayTitle(
    text: String,
    trailing: String? = null,
    trailingColor: Color = Palette.TextMuted,
    color: Color = Palette.TextPrimary,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .width(3.dp)
                .height(13.dp)
                .clip(RoundedCornerShape(1.5.dp))
                .background(chromeBrush(horizontal = false))
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text,
            style = TitleStyle.copy(fontSize = 15.sp, color = color),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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

/**
 * Selectable list row. The selected row is filled with the chrome gradient and
 * all of its text flips to OnChrome ink — unmistakable on both finishes and in
 * greyscale.
 */
@Composable
private fun MenuRow(
    selected: Boolean,
    text: String,
    trailing: String? = null,
    trailingColor: Color = Palette.TextFaint,
    rowHeight: Dp = 29.dp,
) {
    val shape = RoundedCornerShape(5.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .height(rowHeight)
            .clip(shape)
            .then(if (selected) Modifier.background(selectionBrush()) else Modifier.background(Color.Transparent))
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected) "▸" else " ",
            modifier = Modifier.width(13.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Palette.OnChrome else Palette.Accent,
            maxLines = 1,
        )
        Text(
            text,
            modifier = Modifier.weight(1f),
            fontSize = 12.5.sp,
            lineHeight = 15.sp,
            fontWeight = if (selected) FontWeight.Black else FontWeight.Normal,
            color = if (selected) Palette.OnChrome else Palette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                trailing,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) Palette.OnChrome else trailingColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ScrollHint(text: String) {
    Text(
        text,
        fontSize = 9.5.sp,
        lineHeight = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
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
        Spacer(Modifier.height(5.dp))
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
    0 -> state.project.name ?: "name…"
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
// Kit menu: import ZIP / WAVs, kits folder, rescan, delete kit
// ---------------------------------------------------------------------------

@Composable
private fun KitMenuOverlay(overlay: Overlay.KitMenu, state: UiState) {
    val kit = state.kits.getOrNull(state.kitIndex)
    val canDelete = kit != null && !kit.builtin && kit.id != "user"
    Column(Modifier.fillMaxWidth()) {
        OverlayTitle(
            text = "KIT MENU",
            trailing = (kit?.name ?: "NO KIT").uppercase(),
            trailingColor = Palette.TextMuted,
        )
        Spacer(Modifier.height(5.dp))
        KIT_MENU_ITEMS.forEachIndexed { i, item ->
            MenuRow(
                selected = i == overlay.index,
                text = item,
                trailing = when (i) {
                    KIT_MENU_FOLDER -> state.kitsFolderLabel.ifBlank { "Not chosen" }
                    KIT_MENU_RESCAN -> "loads every .zip"
                    KIT_MENU_DELETE -> if (canDelete) "removes kit" else "built-in"
                    else -> null
                },
                trailingColor = Palette.TextFaint,
            )
        }
    }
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
        Row(Modifier.fillMaxWidth().padding(start = 22.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Applies to $rowLabel row",
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.6.sp,
                color = Palette.Accent,
                maxLines = 1,
            )
        }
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
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier
            .height(34.dp)
            .clip(shape)
            .then(if (selected) Modifier.background(selectionBrush()) else Modifier.background(Palette.Panel))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = when {
                    selected && danger -> Palette.Danger
                    selected -> Palette.ChromeHi
                    else -> Palette.Line
                },
                shape = shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = if (selected) FontWeight.Black else FontWeight.SemiBold,
            color = if (selected) Palette.OnChrome else Palette.TextMuted,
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
        OverlayTitle(
            text = title,
            trailing = "${overlay.text.trim().length}/$MAX_NAME_LENGTH",
            trailingColor = Palette.TextFaint,
        )
        Spacer(Modifier.height(6.dp))
        val boxShape = RoundedCornerShape(6.dp)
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
                                .then(if (selected) Modifier.background(selectionBrush()) else Modifier.background(Palette.Panel))
                                .then(
                                    if (selected) Modifier
                                    else Modifier.border(1.dp, Palette.Line, shape)
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (ch == ' ') "␣" else ch.toString(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Palette.OnChrome else Palette.TextPrimary,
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
// Message (info / error, e.g. export result, controls help, quick start, engine status)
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
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(3.dp)
                    .height(15.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .then(if (error) Modifier.background(Palette.Danger) else Modifier.background(chromeBrush(horizontal = false)))
            )
            Spacer(Modifier.width(7.dp))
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
        OverlayTitle(text = "STORAGE LOCATION", trailing = "PROJECTS · SOUNDS · EXPORTS", trailingColor = Palette.TextFaint)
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
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                overlay.options.forEachIndexed { i, opt ->
                    StorageRow(selected = i == overlay.index, opt = opt)
                }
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
            .then(if (selected) Modifier.background(selectionBrush()) else Modifier.background(Color.Transparent))
            .padding(horizontal = 9.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected) "▸" else " ",
            modifier = Modifier.width(13.dp),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (selected) Palette.OnChrome else Palette.Accent,
            maxLines = 1,
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    opt.label,
                    fontSize = 12.5.sp,
                    lineHeight = 15.sp,
                    fontWeight = if (selected) FontWeight.Black else FontWeight.Normal,
                    color = if (selected) Palette.OnChrome else Palette.TextMuted,
                    maxLines = 1,
                )
                if (opt.active) {
                    Spacer(Modifier.width(7.dp))
                    if (selected) {
                        Badge("ACTIVE", Palette.ChromeHi, Palette.OnChrome)
                    } else {
                        Badge("ACTIVE", Palette.Accent, Palette.AccentWash)
                    }
                }
            }
            Text(
                opt.detail,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                color = if (selected) Palette.OnChrome.copy(alpha = 0.75f) else Palette.TextFaint,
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
private fun ActionHint(key: String, label: String, primary: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        KeyCap(key, accent = primary, big = true)
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = HintLabelStyle.copy(color = if (primary) Palette.TextPrimary else Palette.TextMuted),
            maxLines = 1,
        )
    }
}

/**
 * Update card. On launch this opens by itself when a newer GitHub release is
 * found; the layout is deliberately calm: version headline, short notes, one
 * primary action and a quiet way out.
 */
@Composable
private fun UpdateOverlay(overlay: Overlay.Update) {
    val st = overlay.state
    val failed = st is UpdateUi.Failed
    Column(Modifier.fillMaxWidth()) {
        OverlayTitle(
            text = when (st) {
                is UpdateUi.Available, is UpdateUi.Downloading, is UpdateUi.Ready -> "SOFTWARE UPDATE"
                else -> "UPDATES"
            },
            trailing = "GITHUB RELEASES",
            trailingColor = Palette.TextFaint,
            color = if (failed) Palette.Danger else Palette.TextPrimary,
        )
        Spacer(Modifier.height(10.dp))
        when (st) {
            UpdateUi.Checking -> {
                Text("Checking for updates…", style = BodyStyle.copy(color = Palette.TextMuted))
            }
            is UpdateUi.UpToDate -> {
                Text("You're up to date", style = BodyStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(3.dp))
                Text(
                    "Beatbox ${st.version} is the latest release.",
                    style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 11.5.sp),
                )
            }
            UpdateUi.NoReleases -> {
                Text("No published releases yet", style = BodyStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(3.dp))
                Text(
                    "New versions published on GitHub will show up here.",
                    style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 11.5.sp),
                )
            }
            is UpdateUi.Available -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Beatbox ${st.version}",
                            fontSize = 22.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 0.2.sp,
                            color = Palette.TextPrimary,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(2.dp))
                        val size = if (st.sizeBytes > 0) " · ${formatBytes(st.sizeBytes)}" else ""
                        Text(
                            "INSTALLED ${st.currentVersion}$size",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            color = Palette.TextFaint,
                            maxLines = 1,
                        )
                    }
                    TagPill("v${st.currentVersion}  →  v${st.version}", active = true)
                }
                val notes = st.notes.trim()
                if (notes.isNotEmpty()) {
                    Spacer(Modifier.height(9.dp))
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Palette.Panel)
                            .border(1.dp, Palette.Line, RoundedCornerShape(6.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .heightIn(max = 96.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            notes.take(520),
                            style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 11.5.sp, lineHeight = 16.sp),
                        )
                    }
                }
                Spacer(Modifier.height(11.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    ActionHint("A", "Update now")
                    Spacer(Modifier.width(16.dp))
                    ActionHint("B", "Not now", primary = false)
                    Spacer(Modifier.weight(1f))
                    Text(
                        "Package and signing key are verified before install",
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        color = Palette.TextFaint,
                        maxLines = 1,
                    )
                }
            }
            is UpdateUi.Downloading -> {
                Text("Downloading Beatbox ${st.version}", style = BodyStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(9.dp))
                val frac = if (st.totalBytes > 0) (st.doneBytes.toFloat() / st.totalBytes).coerceIn(0f, 1f) else 0f
                ChromeMeterBar(fraction = frac, modifier = Modifier.fillMaxWidth(), height = 8.dp)
                Spacer(Modifier.height(7.dp))
                Text(
                    if (st.totalBytes > 0) "${formatBytes(st.doneBytes)} of ${formatBytes(st.totalBytes)}" else "${formatBytes(st.doneBytes)} downloaded",
                    style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace),
                )
            }
            is UpdateUi.Ready -> {
                Text("Beatbox ${st.version} is ready", style = BodyStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(3.dp))
                Text(
                    "Android will ask you to confirm the install. Your beats and settings stay untouched.",
                    style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 11.5.sp),
                )
                Spacer(Modifier.height(11.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ActionHint("A", "Install now")
                    Spacer(Modifier.width(16.dp))
                    ActionHint("B", "Later", primary = false)
                }
            }
            is UpdateUi.Failed -> {
                Text("Update check failed", style = BodyStyle.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Palette.Danger))
                Spacer(Modifier.height(3.dp))
                Text(st.message, style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ActionHint("A", "Close")
                    Spacer(Modifier.width(16.dp))
                    Text("Or try again from Project menu ▸ Check for updates", fontSize = 10.sp, color = Palette.TextFaint, maxLines = 1)
                }
            }
        }
    }
}
