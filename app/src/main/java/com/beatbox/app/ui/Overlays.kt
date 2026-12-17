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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun OverlayHost(overlay: Overlay, state: UiState) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xB8000000))
            .safeDrawingPadding()
            .padding(18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .widthIn(max = 660.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Palette.PanelRaised)
                .border(1.dp, Palette.LineStrong, RoundedCornerShape(10.dp))
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            when (overlay) {
                is Overlay.Menu -> MenuOverlay(overlay, state)
                is Overlay.RowMenu -> RowMenuOverlay(overlay, state)
                is Overlay.Projects -> ProjectsOverlay(overlay)
                is Overlay.Confirm -> ConfirmOverlay(overlay)
                is Overlay.NameEditor -> NameEditorOverlay(overlay)
                is Overlay.Message -> MessageOverlay(overlay)
                is Overlay.Storage -> StorageOverlay(overlay)
                is Overlay.Update -> UpdateOverlay(overlay)
            }
        }
    }
}

@Composable
private fun PanelTitle(text: String, color: Color = Palette.TextPrimary) {
    Text(text, style = TitleStyle.copy(color = color))
}

@Composable
private fun SelectableRow(
    selected: Boolean,
    text: String,
    trailing: String? = null,
    trailingColor: Color = Palette.TextFaint,
) {
    val shape = RoundedCornerShape(5.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .height(31.dp)
            .padding(vertical = 1.5.dp)
            .clip(shape)
            .background(if (selected) Palette.PanelHigh else Color.Transparent)
            .border(if (selected) 1.5.dp else 0.dp, if (selected) Palette.Amber else Color.Transparent, shape)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (selected) "▸" else " ",
            fontSize = 12.sp,
            color = Palette.Amber,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Palette.TextPrimary else Palette.TextMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                trailing,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.5.sp,
                color = trailingColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ScrollHint(text: String) {
    Text(text, fontSize = 9.5.sp, color = Palette.TextFaint, modifier = Modifier.padding(start = 22.dp, top = 1.dp, bottom = 1.dp))
}

@Composable
private fun MenuOverlay(overlay: Overlay.Menu, state: UiState) {
    val window = 6
    val n = MENU_ITEMS.size
    val start = (overlay.index - window / 2).coerceIn(0, (n - window).coerceAtLeast(0))
    val end = (start + window).coerceAtMost(n)
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            PanelTitle("PROJECT")
            Spacer(Modifier.weight(1f))
            Text(
                (state.project.name ?: "UNSAVED") + if (state.dirty) " · EDITED" else "",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.1.sp,
                color = if (state.dirty) Palette.Amber else Palette.TextMuted,
            )
        }
        Spacer(Modifier.height(10.dp))
        if (start > 0) ScrollHint("▲ $start more")
        for (i in start until end) {
            SelectableRow(
                selected = i == overlay.index,
                text = MENU_ITEMS[i],
                trailing = menuTrailing(i, state),
            )
        }
        if (end < n) ScrollHint("▼ ${n - end} more")
    }
}

private fun menuTrailing(index: Int, state: UiState): String? = when (index) {
    0 -> if (state.project.name != null) "\"${state.project.name}\"" else "name…"
    2 -> "load"
    3 -> "4 bars"
    4 -> state.storageLabel
    5 -> state.updateBadge ?: "GitHub"
    7 -> when (val e = state.engine) {
        is EngineUi.Ready -> "${e.status.sampleRate} Hz"
        else -> null
    }
    else -> null
}

@Composable
private fun RowMenuOverlay(overlay: Overlay.RowMenu, state: UiState) {
    val labels = labelsFor(state)
    val muted = state.project.rows.getOrNull(overlay.row)?.mute ?: false
    val items = listOf(if (muted) "Unmute row" else "Mute row", "Clear all hits", "Close")
    Column {
        PanelTitle("${labels.getOrNull(overlay.row) ?: "ROW"} ROW")
        Spacer(Modifier.height(10.dp))
        items.forEachIndexed { i, item ->
            SelectableRow(selected = i == overlay.index, text = item)
        }
    }
}

@Composable
private fun ProjectsOverlay(overlay: Overlay.Projects) {
    val items = overlay.items
    val n = items.size
    val window = 5
    val start = (overlay.index - window / 2).coerceIn(0, (n - window).coerceAtLeast(0))
    val end = (start + window).coerceAtMost(n)
    val fmt = remember { SimpleDateFormat("MMM d", Locale.US) }

    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            PanelTitle("PROJECTS")
            Spacer(Modifier.weight(1f))
            Text("$n SAVED", fontSize = 10.sp, letterSpacing = 1.1.sp, color = Palette.TextMuted, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        if (start > 0) {
            Text("▲ $start more", fontSize = 10.sp, color = Palette.TextFaint, modifier = Modifier.padding(start = 20.dp))
        }
        for (i in start until end) {
            val p = items[i]
            SelectableRow(
                selected = i == overlay.index,
                text = p.name,
                trailing = "${p.bpm.roundToInt()} BPM · ${fmt.format(Date(p.modifiedAt))}",
            )
        }
        if (end < n) {
            Text("▼ ${n - end} more", fontSize = 10.sp, color = Palette.TextFaint, modifier = Modifier.padding(start = 20.dp))
        }
    }
}

@Composable
private fun ConfirmOverlay(overlay: Overlay.Confirm) {
    val confirmLabel = when (overlay.action) {
        ConfirmAction.NEW_PROJECT -> "Start new"
        ConfirmAction.SAVE_OVERWRITE -> "Overwrite"
        ConfirmAction.DELETE_PROJECT -> "Delete"
    }
    Column {
        PanelTitle(overlay.title)
        Spacer(Modifier.height(8.dp))
        Text(overlay.message, style = BodyStyle.copy(color = Palette.TextMuted))
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ConfirmChip("Cancel", overlay.index == 0, danger = false, modifier = Modifier.weight(1f))
            ConfirmChip(confirmLabel, overlay.index == 1, danger = true, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun ConfirmChip(label: String, selected: Boolean, danger: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier
            .height(36.dp)
            .clip(shape)
            .background(if (selected) Palette.PanelHigh else Palette.Panel)
            .border(if (selected) 1.5.dp else 1.dp, if (selected) Palette.Amber else Palette.Line, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) (if (danger) Palette.Amber else Palette.TextPrimary) else Palette.TextMuted,
        )
    }
}

@Composable
private fun NameEditorOverlay(overlay: Overlay.NameEditor) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            PanelTitle("PROJECT NAME")
            Spacer(Modifier.weight(1f))
            Text("${overlay.text.trim().length}/$MAX_NAME_LEN", fontSize = 10.sp, color = Palette.TextFaint, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Palette.Graphite)
                .border(1.dp, Palette.LineStrong, RoundedCornerShape(5.dp))
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val shown = overlay.text.trimStart()
                Text(
                    shown.ifEmpty { " " },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp,
                    color = if (shown.isEmpty()) Color.Transparent else Palette.TextPrimary,
                    maxLines = 1,
                )
                Box(
                    Modifier
                        .width(9.dp)
                        .height(20.dp)
                        .background(Palette.Amber)
                )
            }
        }
        Spacer(Modifier.height(9.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            NAME_CHARS.forEachIndexed { r, rowChars ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    rowChars.forEachIndexed { c, ch ->
                        val selected = overlay.row == r && overlay.col == c
                        val shape = RoundedCornerShape(4.dp)
                        Box(
                            Modifier
                                .weight(1f)
                                .height(27.dp)
                                .clip(shape)
                                .background(if (selected) Palette.Amber else Palette.Panel)
                                .border(if (selected) 0.dp else 1.dp, if (selected) Palette.Amber else Palette.Line, shape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (ch == ' ') "␣" else ch.toString(),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Palette.AmberInk else Palette.TextPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val MAX_NAME_LEN = com.beatbox.app.model.MAX_NAME_LENGTH

@Composable
private fun MessageOverlay(overlay: Overlay.Message) {
    Column {
        PanelTitle(overlay.title, color = if (overlay.tone == MessageTone.ERROR) Palette.Danger else Palette.TextPrimary)
        Spacer(Modifier.height(10.dp))
        overlay.lines.forEachIndexed { i, line ->
            Text(
                line,
                style = BodyStyle.copy(
                    fontFamily = if (i == 0 && overlay.title == "Exported WAV") FontFamily.Monospace else null,
                    color = if (i == 0) Palette.TextPrimary else Palette.TextMuted,
                ),
            )
            if (i < overlay.lines.size - 1) Spacer(Modifier.height(4.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(3.dp))
                    .background(Palette.PanelHigh)
                    .border(1.dp, Palette.LineStrong, RoundedCornerShape(3.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text("A", style = KeyCapTextStyle)
            }
            Spacer(Modifier.width(6.dp))
            Text("Close", style = HintLabelStyle)
        }
    }
}

@Composable
private fun Tag(text: String) {
    Box(
        Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(Palette.AmberDeep.copy(alpha = 0.4f))
            .padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(text, fontSize = 7.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, color = Palette.Amber)
    }
}

@Composable
private fun StorageOverlay(overlay: Overlay.Storage) {
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            PanelTitle("STORAGE LOCATION")
            Spacer(Modifier.weight(1f))
            Text("PROJECTS · SOUNDS · EXPORTS", fontSize = 9.sp, letterSpacing = 1.1.sp, color = Palette.TextFaint, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Choose where Beatbox keeps your projects, imported sounds and exports. Existing files are copied across when you switch.",
            style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp),
        )
        Spacer(Modifier.height(8.dp))
        overlay.options.forEachIndexed { i, opt ->
            val selected = i == overlay.index
            val shape = RoundedCornerShape(5.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 1.5.dp)
                    .clip(shape)
                    .background(if (selected) Palette.PanelHigh else Color.Transparent)
                    .border(if (selected) 1.5.dp else 0.dp, if (selected) Palette.Amber else Color.Transparent, shape)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (selected) "▸" else " ", fontSize = 12.sp, color = Palette.Amber, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            opt.label,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) Palette.TextPrimary else Palette.TextMuted,
                        )
                        if (opt.active) {
                            Spacer(Modifier.width(8.dp))
                            Tag("ACTIVE")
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
    }
}

private fun formatBytes(b: Long): String = when {
    b >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", b / (1024.0 * 1024.0))
    b >= 1024 -> String.format(Locale.US, "%.0f KB", b / 1024.0)
    else -> "$b B"
}

@Composable
private fun UpdateOverlay(overlay: Overlay.Update) {
    val st = overlay.state
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            PanelTitle("UPDATES", color = if (st is UpdateUi.Failed) Palette.Danger else Palette.TextPrimary)
            Spacer(Modifier.weight(1f))
            Text("BEATBOX · GITHUB RELEASES", fontSize = 9.sp, letterSpacing = 1.1.sp, color = Palette.TextFaint, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(10.dp))
        when (st) {
            UpdateUi.Checking -> Text("Checking GitHub for a newer release…", style = BodyStyle.copy(color = Palette.TextMuted))
            is UpdateUi.UpToDate -> {
                Text("Beatbox ${st.version} is up to date.", style = BodyStyle)
                Spacer(Modifier.height(4.dp))
                Text("You are running the latest published release.", style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp))
            }
            UpdateUi.NoReleases -> {
                Text("No published releases found yet.", style = BodyStyle)
                Spacer(Modifier.height(4.dp))
                Text("When a release is published on github.com/1738cordless/beatbox it will appear here.", style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp))
            }
            is UpdateUi.Available -> {
                Text("Version ${st.version} is available", style = BodyStyle.copy(fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.height(4.dp))
                val size = if (st.sizeBytes > 0) " · ${formatBytes(st.sizeBytes)}" else ""
                Text("Installed ${st.currentVersion}$size", style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp))
                val notes = st.notes.trim()
                if (notes.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(notes.take(320), style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 11.5.sp), maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(8.dp))
                Text("The download is checked for the right package and signing key before Android offers to install it.", style = BodyStyle.copy(color = Palette.TextFaint, fontSize = 11.sp))
            }
            is UpdateUi.Downloading -> {
                Text("Downloading ${st.version}…", style = BodyStyle)
                Spacer(Modifier.height(8.dp))
                val frac = if (st.totalBytes > 0) (st.doneBytes.toFloat() / st.totalBytes).coerceIn(0f, 1f) else 0f
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Palette.Panel)
                ) {
                    Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(Palette.Amber))
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    if (st.totalBytes > 0) "${formatBytes(st.doneBytes)} of ${formatBytes(st.totalBytes)}" else "${formatBytes(st.doneBytes)} downloaded",
                    style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 11.5.sp, fontFamily = FontFamily.Monospace),
                )
            }
            is UpdateUi.Ready -> {
                Text("Beatbox ${st.version} is ready to install.", style = BodyStyle)
                Spacer(Modifier.height(4.dp))
                Text("Android's installer will ask you to confirm. Your beats and settings stay untouched.", style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp))
            }
            is UpdateUi.Failed -> {
                Text(st.message, style = BodyStyle)
                Spacer(Modifier.height(4.dp))
                Text("Check your connection and try again from the project menu.", style = BodyStyle.copy(color = Palette.TextMuted, fontSize = 12.sp))
            }
        }
    }
}
