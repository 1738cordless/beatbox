package com.beatbox.app.ui

import com.beatbox.app.audio.EngineStatus
import com.beatbox.app.audio.KitInfo
import com.beatbox.app.audio.SoundInfo
import com.beatbox.app.model.BASS_ROW
import com.beatbox.app.model.ProjectData
import com.beatbox.app.model.ProjectSummary
import com.beatbox.app.model.Projects
import com.beatbox.app.model.ROWS
import com.beatbox.app.model.STEPS
import java.util.Locale
import kotlin.math.roundToInt

enum class Screen(val title: String) {
    BEAT("BEAT"),
    PADS("PADS"),
    SOUND("SOUND"),
    PIANO("PIANO ROLL"),
    SONG("PLAYLIST"),
    MIXER("MIXER"),
    KIT("KIT"),
    SETTINGS("SETTINGS");

    /** Compact code shown on the always-visible left tab rail. */
    val railCode: String
        get() = when (this) {
            BEAT -> "BEAT"
            PADS -> "PADS"
            SOUND -> "SND"
            PIANO -> "808"
            SONG -> "PLY"
            MIXER -> "MIX"
            KIT -> "KIT"
            SETTINGS -> "SET"
        }

    /** Next screen in the L1/R1 cycle. PADS is entered with R2, so it is skipped here. */
    fun next(): Screen {
        var n = entries[(ordinal + 1) % entries.size]
        if (n == PADS) n = entries[(n.ordinal + 1) % entries.size]
        return n
    }

    /** Previous screen in the L1/R1 cycle (PADS skipped). */
    fun prev(): Screen {
        var p = entries[(ordinal + entries.size - 1) % entries.size]
        if (p == PADS) p = entries[(p.ordinal + entries.size - 1) % entries.size]
        return p
    }
}

enum class Focus { GRID, TEMPO, SWING }

data class Cursor(val row: Int = 0, val step: Int = 0, val focus: Focus = Focus.GRID)

data class PianoCursor(val step: Int = 0, val semis: Int = 0)

const val PIANO_MIN_SEMIS = -12
const val PIANO_MAX_SEMIS = 12
const val PIANO_VISIBLE_ROWS = 9

const val SOUND_PARAM_COUNT = 7
val SOUND_PARAM_LABELS = listOf("PITCH", "TRIM", "ATTACK", "RELEASE", "CUTOFF", "DRIVE", "REVERSE")

const val PAD_COUNT = 8
const val PAD_BANK_A = 0
const val PAD_BANK_B = 1

const val SONG_SLOTS_VISIBLE = 8
const val SONG_MAX_SLOTS = 32

sealed interface EngineUi {
    data object Loading : EngineUi
    data class Ready(val status: EngineStatus) : EngineUi
    data class Reconnecting(val status: EngineStatus?) : EngineUi
    data class Error(val message: String, val code: Int) : EngineUi
}

enum class ConfirmAction { NEW_PROJECT, SAVE_OVERWRITE, DELETE_PROJECT, DELETE_PRESET }

enum class MessageTone { INFO, ERROR }

enum class NamePurpose { PROJECT, PRESET }

enum class DrawerAction { SCREEN, NEW_PROJECT, OPEN_PROJECT, IMPORT_SOUNDS, IMPORT_KIT, PROJECT_MENU, TOUR, HELP, CLOSE }

data class DrawerItem(
    val action: DrawerAction,
    val title: String,
    val subtitle: String,
    val screen: Screen? = null,
)

const val DRAWER_SCREEN_COUNT = 8

/** Items of the left tab drawer: eight screens, then project/library actions. */
val DRAWER_ITEMS: List<DrawerItem> = listOf(
    DrawerItem(DrawerAction.SCREEN, "Beat", "16-step sequencer · 8 tracks", Screen.BEAT),
    DrawerItem(DrawerAction.SCREEN, "Pads", "8 performance pads · record & repeat", Screen.PADS),
    DrawerItem(DrawerAction.SCREEN, "Sound editor", "Key, filter and tone per track", Screen.SOUND),
    DrawerItem(DrawerAction.SCREEN, "Piano roll", "Notes for every track · slide, velocity", Screen.PIANO),
    DrawerItem(DrawerAction.SCREEN, "Playlist", "Arrange patterns into a song", Screen.SONG),
    DrawerItem(DrawerAction.SCREEN, "Mixer", "Level, pan, mute, solo", Screen.MIXER),
    DrawerItem(DrawerAction.SCREEN, "Kits", "Browse kits · import ZIP kits and WAVs", Screen.KIT),
    DrawerItem(DrawerAction.SCREEN, "Settings", "Accent colour, kits folder, updates", Screen.SETTINGS),
    DrawerItem(DrawerAction.NEW_PROJECT, "New project", "Start a fresh beat"),
    DrawerItem(DrawerAction.OPEN_PROJECT, "Open project…", "Load a saved beat"),
    DrawerItem(DrawerAction.IMPORT_SOUNDS, "Import WAVs…", "Add single sounds to Imported WAVs"),
    DrawerItem(DrawerAction.IMPORT_KIT, "Import kit (.zip)…", "Install a drum-kit archive as a kit"),
    DrawerItem(DrawerAction.PROJECT_MENU, "Project menu", "Save, export, updates, help"),
    DrawerItem(DrawerAction.TOUR, "Quick start", "The six controls you need"),
    DrawerItem(DrawerAction.HELP, "Controls & help", "Full controller reference"),
    DrawerItem(DrawerAction.CLOSE, "Close drawer", "Back to the music"),
)

fun drawerItemText(item: DrawerItem): String = item.title
fun drawerItemSubtitle(item: DrawerItem): String = item.subtitle

/** First-run / Quick start overlay copy. One line per essential controller idea. */
val QUICK_START_TITLE = "Quick start"
val QUICK_START_LINES: List<String> = listOf(
    "1 · BEAT — D-pad moves the cursor, A adds or removes a hit, START plays the loop.",
    "2 · HOLD A + D-PAD — ▲▼ changes a hit's volume, ◀▶ changes its pitch/key.",
    "3 · SELECT — opens the tab drawer: Pads, Sound editor, Piano roll, Playlist, Mixer, Kits, Settings.",
    "4 · PLAYLIST — put patterns A–H on bars to build a song; START plays from bar 1.",
    "5 · KITS — ◀▶ switches kit, ▲▼ picks a sound, A assigns it. X imports a kit ZIP; drop ZIPs into your kits folder from Settings.",
    "6 · SETTINGS — change the accent colour and choose the folder where your drum-kit ZIPs live.",
    "7 · BACK (handheld back button) — opens the project menu: save, export, updates, help. R2 toggles pads.",
)

enum class StorageKind { INTERNAL, SD, CHOOSE_FOLDER }

data class StorageOption(val kind: StorageKind, val label: String, val detail: String, val active: Boolean)

sealed interface UpdateUi {
    data object Checking : UpdateUi
    data class UpToDate(val version: String) : UpdateUi
    data class Available(val version: String, val notes: String, val sizeBytes: Long, val currentVersion: String) : UpdateUi
    data class Downloading(val version: String, val doneBytes: Long, val totalBytes: Long) : UpdateUi
    data class Ready(val version: String, val filePath: String) : UpdateUi
    data object NoReleases : UpdateUi
    data class Failed(val message: String) : UpdateUi
}

/** Kit screen action menu (Y on Kits): import, kits folder, rescan, delete. */
val KIT_MENU_ITEMS: List<String> = listOf(
    "Import kit (.zip)…",
    "Import WAV files…",
    "Kits folder…",
    "Rescan kits folder",
    "Delete this kit",
    "Close",
)
const val KIT_MENU_IMPORT_ZIP = 0
const val KIT_MENU_IMPORT_WAV = 1
const val KIT_MENU_FOLDER = 2
const val KIT_MENU_RESCAN = 3
const val KIT_MENU_DELETE = 4

// Settings rows: row 0 is the accent colour strip; 1.. are actions.
val SETTINGS_ACTIONS: List<String> = listOf(
    "Kits folder…",
    "Rescan kits folder",
    "Import kit (.zip)…",
    "Storage location…",
    "Check for updates…",
    "Quick start",
    "Controls & help",
)
const val SETTINGS_ACTION_FOLDER = 1
const val SETTINGS_ACTION_RESCAN = 2
const val SETTINGS_ACTION_IMPORT_ZIP = 3
const val SETTINGS_ACTION_STORAGE = 4
const val SETTINGS_ACTION_UPDATES = 5
const val SETTINGS_ACTION_TOUR = 6
const val SETTINGS_ACTION_HELP = 7
const val SETTINGS_ROW_COUNT = 8

sealed interface Overlay {
    data class Menu(val index: Int = 0) : Overlay
    data class RowMenu(val row: Int, val index: Int = 0) : Overlay
    data class KitMenu(val index: Int = 0) : Overlay
    data class Projects(val index: Int = 0, val items: List<ProjectSummary> = emptyList()) : Overlay
    data class Presets(val index: Int = 0, val items: List<String> = emptyList()) : Overlay
    data class Confirm(
        val title: String,
        val message: String,
        val action: ConfirmAction,
        val payload: String? = null,
        val index: Int = 0,
    ) : Overlay

    data class NameEditor(
        val text: String,
        val col: Int = 0,
        val row: Int = 0,
        val purpose: NamePurpose = NamePurpose.PROJECT,
    ) : Overlay

    data class Message(
        val title: String,
        val lines: List<String>,
        val tone: MessageTone = MessageTone.INFO,
    ) : Overlay

    data class Storage(val index: Int = 0, val options: List<StorageOption> = emptyList()) : Overlay
    data class Update(val state: UpdateUi) : Overlay
    data class Drawer(val index: Int = 0) : Overlay
}

data class TraceStats(
    val samples: Int = 0,
    val medianMs: Double = 0.0,
    val p95Ms: Double = 0.0,
    val maxMs: Double = 0.0,
)

data class UiState(
    val accent: AccentChoice = AccentChoice.WHITE,
    val screen: Screen = Screen.BEAT,
    val cursor: Cursor = Cursor(),
    val project: ProjectData,
    val patternIndex: Int = 0,
    val songMode: Boolean = false,
    val dirty: Boolean = false,
    val playing: Boolean = false,
    val library: List<SoundInfo> = emptyList(),
    /** All kits in display order; the Kits screen shows one kit at a time. */
    val kits: List<KitInfo> = emptyList(),
    /** Selected kit on the Kits screen (index into [kits]). */
    val kitIndex: Int = 0,
    /** Selected sound within the current kit. */
    val kitCursor: Int = 0,
    /** Where drum-kit ZIP files are picked up from (shown in Settings and Kits). */
    val kitsFolderLabel: String = "",
    /** Selected row on the Settings screen: 0 = accent colour, 1.. = actions. */
    val settingsCursor: Int = 0,
    val overlay: Overlay? = null,
    val engine: EngineUi = EngineUi.Loading,
    val aHeld: Boolean = false,
    val l2Held: Boolean = false,
    val toast: String? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val flashCell: Int = -1,
    val flashTick: Int = 0,
    val updateBadge: String? = null,
    val storageLabel: String = "App storage",
    // Pad screen
    val padBank: Int = PAD_BANK_A,
    val recordArmed: Boolean = false,
    val repeatHeld: Boolean = false,
    val padFlash: Int = -1,
    val padFlashTick: Int = 0,
    // Sound editor
    val soundCursor: Int = 0,
    // Piano roll
    val pianoCursor: PianoCursor = PianoCursor(),
    /** Track (row) the piano roll edits. Switch with L2 + ▲▼ on the roll screen. */
    val rollRow: Int = BASS_ROW,
    // Song
    val songCursor: Int = 0,
    // Mixer
    val mixerCursor: Int = 0,
    // Presets available in the active storage
    val presets: List<String> = emptyList(),
) {
    val activePattern get() = project.patterns.getOrElse(patternIndex) { project.patterns.first() }
    val activeRow get() = project.rows.getOrElse(cursor.row) { project.rows.first() }
}

/** Uppercase short label for a row, derived from the sound currently on it. */
fun rowLabelOf(soundName: String): String {
    val up = soundName.trim().uppercase(Locale.US)
    return when (up) {
        "CLOSED HAT" -> "CL HAT"
        "OPEN HAT" -> "OP HAT"
        else -> if (up.length > 9) up.take(8) + "." else up
    }
}

fun patternLetter(index: Int): String = ('A' + index.coerceIn(0, 15)).toString()

/** Pad order: 0 ▲, 1 ▼, 2 ◀, 3 ▶ (D-pad), 4 A, 5 B, 6 X, 7 Y. */
fun padKeyHint(pad: Int): String = when (pad) {
    0 -> "▲"
    1 -> "▼"
    2 -> "◀"
    3 -> "▶"
    4 -> "A"
    5 -> "B"
    6 -> "X"
    7 -> "Y"
    else -> "?"
}

data class PadTarget(val pad: Int, val rowIndex: Int, val sound: SoundInfo?, val label: String, val key: String)

/**
 * Resolves what a pad triggers. Bank A maps the eight pads to the eight rows.
 * Bank B maps them to library sounds beyond the eight rows (extra kit sounds
 * and imported samples).
 */
fun padTarget(state: UiState, pad: Int): PadTarget {
    if (state.padBank == PAD_BANK_A) {
        val row = pad.coerceIn(0, ROWS - 1)
        val rs = state.project.rows.getOrNull(row)
        val info = state.library.firstOrNull { it.id == rs?.soundId }
        val name = info?.name ?: Projects.DEFAULT_ROW_LABELS.getOrElse(row) { "—" }
        return PadTarget(pad, row, info, rowLabelOf(name), padKeyHint(pad))
    }
    val info = state.library.getOrNull(ROWS + pad)
    return PadTarget(pad, -1, info, if (info != null) rowLabelOf(info.name) else "—", padKeyHint(pad))
}

/** Value text shown next to a sound-editor parameter. */
fun soundParamValueText(p: com.beatbox.app.model.SoundParams, index: Int): String = when (index) {
    0 -> signedText(p.semitone) + " st " + semitoneName(p.semitone)
    1 -> p.trimMs.toString() + " ms"
    2 -> p.attackMs.toString() + " ms"
    3 -> p.releaseMs.toString() + " ms"
    4 -> if (p.cutoffHz <= 0) "OFF" else p.cutoffHz.toString() + " Hz"
    5 -> (p.drive * 100f).roundToInt().toString() + "%"
    6 -> if (p.reverse) "ON" else "OFF"
    else -> ""
}

/** 0..1 fill used for parameter bars in the sound editor. */
fun soundParamFraction(p: com.beatbox.app.model.SoundParams, index: Int): Float = when (index) {
    0 -> (p.semitone + 24) / 48f
    1 -> p.trimMs / 2000f
    2 -> p.attackMs / 500f
    3 -> p.releaseMs / 2000f
    4 -> if (p.cutoffHz <= 0) 0f else (p.cutoffHz - 150) / (14000f - 150f)
    5 -> p.drive
    6 -> if (p.reverse) 1f else 0f
    else -> 0f
}

/** First pitch row (top) of the visible piano-roll window for a cursor pitch. */
fun pianoWindowTop(cursorSemis: Int): Int {
    val half = PIANO_VISIBLE_ROWS / 2
    return (cursorSemis + half).coerceIn(PIANO_MIN_SEMIS + PIANO_VISIBLE_ROWS - 1, PIANO_MAX_SEMIS) - (PIANO_VISIBLE_ROWS - 1)
}

fun semitoneName(semis: Int): String {
    val names = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    // 0 semitones is the sample root (C2 for the built-in 808); label relative to C.
    return names[((semis % 12) + 12) % 12]
}

/** Number of song slots to show (always at least one row of eight). */
fun songSlotCount(state: UiState): Int {
    val cursorSlot = state.songCursor.coerceAtLeast(0)
    val wanted = maxOf(SONG_SLOTS_VISIBLE, state.project.song.size, cursorSlot + 1)
    val all = if (state.screen == Screen.SONG) wanted else maxOf(SONG_SLOTS_VISIBLE, state.project.song.size)
    return all.coerceAtMost(SONG_MAX_SLOTS)
}

val NAME_CHARS: List<String> = listOf(
    "ABCDEFGHIJ",
    "KLMNOPQRST",
    "UVWXYZ0123",
    "456789.-_ ",
)

/**
 * Sounds of the kit currently selected on the Kits screen. [UiState.kitCursor]
 * indexes into this list, and the list is what the Kits screen renders.
 */
fun kitSounds(state: UiState): List<SoundInfo> {
    val kit = state.kits.getOrNull(state.kitIndex) ?: return emptyList()
    val ids = kit.soundIds.toHashSet()
    return state.library.filter { it.id in ids }
}

val MENU_ITEMS: List<String> = listOf(
    "Save",
    "Save as…",
    "Open project…",
    "New project",
    "Import sounds…",
    "Export WAV",
    "Storage location…",
    "Check for updates",
    "Engine status",
    "Controls & help",
    "Close",
)

const val MENU_IMPORT = 4
const val MENU_EXPORT = 5
const val MENU_STORAGE = 6
const val MENU_UPDATES = 7
const val MENU_STATUS = 8
const val MENU_HELP = 9
