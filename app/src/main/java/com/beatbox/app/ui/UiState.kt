package com.beatbox.app.ui

import com.beatbox.app.audio.EngineStatus
import com.beatbox.app.audio.SoundInfo
import com.beatbox.app.model.ProjectData
import com.beatbox.app.model.ProjectSummary

enum class Screen { BEAT, KIT }

enum class Focus { GRID, TEMPO, SWING }

data class Cursor(val row: Int = 0, val step: Int = 0, val focus: Focus = Focus.GRID)

sealed interface EngineUi {
    data object Loading : EngineUi
    data class Ready(val status: EngineStatus) : EngineUi
    data class Reconnecting(val status: EngineStatus?) : EngineUi
    data class Error(val message: String, val code: Int) : EngineUi
}

enum class ConfirmAction { NEW_PROJECT, SAVE_OVERWRITE, DELETE_PROJECT }

enum class MessageTone { INFO, ERROR }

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

sealed interface Overlay {
    data class Menu(val index: Int = 0) : Overlay
    data class RowMenu(val row: Int, val index: Int = 0) : Overlay
    data class Projects(val index: Int = 0, val items: List<ProjectSummary> = emptyList()) : Overlay
    data class Confirm(
        val title: String,
        val message: String,
        val action: ConfirmAction,
        val payload: String? = null,
        val index: Int = 0,
    ) : Overlay
    data class NameEditor(val text: String, val col: Int = 0, val row: Int = 0) : Overlay
    data class Message(
        val title: String,
        val lines: List<String>,
        val tone: MessageTone = MessageTone.INFO,
    ) : Overlay
    data class Storage(val index: Int = 0, val options: List<StorageOption> = emptyList()) : Overlay
    data class Update(val state: UpdateUi) : Overlay
}

data class TraceStats(
    val samples: Int = 0,
    val medianMs: Double = 0.0,
    val p95Ms: Double = 0.0,
    val maxMs: Double = 0.0,
)

data class UiState(
    val screen: Screen = Screen.BEAT,
    val cursor: Cursor = Cursor(),
    val project: ProjectData,
    val dirty: Boolean = false,
    val playing: Boolean = false,
    val library: List<SoundInfo> = emptyList(),
    val kitCursor: Int = 0,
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
    val rowLabels: List<String> = DEFAULT_ROW_LABELS,
) {
    companion object {
        val DEFAULT_ROW_LABELS = listOf("KICK", "SNARE", "CLAP", "CLOSED HAT", "OPEN HAT", "808")

    }
}

val NAME_CHARS: List<String> = listOf(
    "ABCDEFGHIJ",
    "KLMNOPQRST",
    "UVWXYZ0123",
    "456789.-_ ",
)

val MENU_ITEMS: List<String> = listOf(
    "Save",
    "Save as…",
    "Open project…",
    "Export WAV",
    "Storage location…",
    "Check for updates",
    "New project",
    "Engine status",
    "Controls & help",
    "Close",
)

/** Uppercase short label for a row, derived from the sound currently on it. */
fun rowLabelOf(soundName: String): String {
    val up = soundName.trim().uppercase(java.util.Locale.US)
    return when (up) {
        "CLOSED HAT" -> "CL HAT"
        "OPEN HAT" -> "OP HAT"
        else -> if (up.length > 9) up.take(8) + "." else up
    }
}
