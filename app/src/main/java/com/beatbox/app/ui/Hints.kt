package com.beatbox.app.ui

import com.beatbox.app.model.Projects
import com.beatbox.app.model.ROWS

data class Hint(val keys: List<String>, val label: String)

/** Uppercase short label for each row, taken from the sound currently assigned to it. */
fun labelsFor(state: UiState): List<String> = (0 until ROWS).map { r ->
    val id = state.project.rows.getOrNull(r)?.soundId
    val name = state.library.firstOrNull { it.id == id }?.name ?: Projects.DEFAULT_ROW_LABELS.getOrElse(r) { "ROW ${r + 1}" }
    rowLabelOf(name)
}

private const val ROW_MENU_ITEMS = 4

private fun l2Hints(state: UiState): List<Hint> {
    val hints = ArrayList<Hint>()
    if (state.screen == Screen.SOUND) {
        hints.add(Hint(listOf("L2", "Y"), "Load preset"))
    }
    if (state.screen == Screen.BEAT && state.cursor.focus == Focus.GRID) {
        hints.add(Hint(listOf("L2", "◀▶"), "Jump a beat"))
    }
    if (state.screen == Screen.PIANO && !state.aHeld) {
        hints.add(Hint(listOf("L2", "◀▶"), "Jump 4 steps"))
        hints.add(Hint(listOf("L2", "▲▼"), "Track"))
    } else {
        hints.add(Hint(listOf("L2", "▲▼"), "Pattern"))
    }
    hints.add(Hint(listOf("L2", "B"), "Undo"))
    hints.add(Hint(listOf("L2", "A"), "Redo"))
    hints.add(Hint(listOf("L2", "X"), "Copy pattern"))
    hints.add(Hint(listOf("L2", "Y"), "Paste pattern"))
    hints.add(Hint(listOf("L2", "START"), if (state.songMode) "Pattern mode" else "Playlist mode"))
    return hints
}

fun hintsFor(state: UiState): List<Hint> {
    state.overlay?.let { overlay ->
        return when (overlay) {
            is Overlay.Menu -> listOf(Hint(listOf("▲", "▼"), "Move"), Hint(listOf("A"), "Open"), Hint(listOf("B"), "Close"))
            is Overlay.RowMenu -> listOf(Hint(listOf("▲", "▼"), "Move"), Hint(listOf("A"), "Select"), Hint(listOf("B"), "Close"))
            is Overlay.KitMenu -> listOf(Hint(listOf("▲", "▼"), "Move"), Hint(listOf("A"), "Select"), Hint(listOf("B"), "Close"))
            is Overlay.Projects -> listOf(
                Hint(listOf("▲", "▼"), "Move"), Hint(listOf("A"), "Load"), Hint(listOf("X"), "Delete"), Hint(listOf("B"), "Close")
            )
            is Overlay.Presets -> listOf(
                Hint(listOf("▲", "▼"), "Move"), Hint(listOf("A"), "Apply"), Hint(listOf("X"), "Delete"), Hint(listOf("B"), "Close")
            )
            is Overlay.Confirm -> listOf(Hint(listOf("◀", "▶"), "Choose"), Hint(listOf("A"), "Confirm"), Hint(listOf("B"), "Cancel"))
            is Overlay.NameEditor -> listOf(
                Hint(listOf("D-PAD"), "Move"), Hint(listOf("A"), "Type"), Hint(listOf("X"), "Delete"),
                Hint(listOf("Y"), "Space"), Hint(listOf("START"), "Save"), Hint(listOf("B"), "Cancel"),
            )
            is Overlay.Message -> listOf(Hint(listOf("A"), "Close"))
            is Overlay.Storage -> listOf(Hint(listOf("▲", "▼"), "Move"), Hint(listOf("A"), "Select"), Hint(listOf("B"), "Back"))
            is Overlay.Update -> when (overlay.state) {
                UpdateUi.Checking -> listOf(Hint(listOf("◌"), "Checking for updates…"))
                is UpdateUi.Downloading -> listOf(Hint(listOf("◌"), "Downloading update…"))
                is UpdateUi.Ready -> listOf(Hint(listOf("A"), "Install update"), Hint(listOf("B"), "Close"))
                is UpdateUi.Available -> listOf(Hint(listOf("A"), "Download"), Hint(listOf("B"), "Close"))
                else -> listOf(Hint(listOf("A"), "Close"))
            }
            is Overlay.Drawer -> listOf(
                Hint(listOf("▲", "▼"), "Move"),
                Hint(listOf("A"), "Open"),
                Hint(listOf("B"), "Close"),
                Hint(listOf("BACK"), "Project menu"),
            )
        }
    }

    return when (val eng = state.engine) {
        is EngineUi.Loading -> listOf(Hint(listOf("◌"), "Starting audio engine…"))
        is EngineUi.Reconnecting -> listOf(Hint(listOf("A"), "Retry"), Hint(listOf("◌"), "Reconnecting to audio device…"))
        is EngineUi.Error -> listOf(Hint(listOf("A"), "Retry audio"), Hint(listOf("BACK"), "Project menu"))
        is EngineUi.Ready -> {
            // Pads treat L2 as the bank-B modifier instead of the shift layer.
            if (state.screen != Screen.PADS && state.l2Held) return l2Hints(state)

            when (state.screen) {
                Screen.PADS -> if (state.l2Held) {
                    listOf(
                        Hint(listOf("L2"), "Bank B — hit pads"),
                        Hint(listOf("R1", "+ PAD"), "Repeat"),
                        Hint(listOf("L1"), if (state.recordArmed) "Record on" else "Record"),
                        Hint(listOf("START"), "Play / stop"),
                        Hint(listOf("R2"), "Exit"),
                    )
                } else {
                    listOf(
                        Hint(listOf("D-PAD · A B X Y"), "Hit pads"),
                        Hint(listOf("L2"), "Hold for bank B"),
                        Hint(listOf("L1"), if (state.recordArmed) "Record on" else "Record"),
                        Hint(listOf("R1", "+ PAD"), "Repeat"),
                        Hint(listOf("START"), "Play / stop"),
                        Hint(listOf("R2"), "Exit"),
                    )
                }

                Screen.SOUND -> listOf(
                    Hint(listOf("A"), "Next track"),
                    Hint(listOf("◀", "▶"), "Adjust"),
                    Hint(listOf("▲", "▼"), "Parameter"),
                    Hint(listOf("X"), "Preview"),
                    Hint(listOf("Y"), "Save preset"),
                    Hint(listOf("B"), "Beat"),
                )

                Screen.PIANO -> if (state.aHeld) {
                    val note = Projects.noteAt(state.activePattern, state.pianoCursor.step, state.rollRow)
                    if (note != null) {
                        listOf(
                            Hint(listOf("A", "◀▶"), "Length"),
                            Hint(listOf("A", "▲▼"), "Velocity"),
                            Hint(listOf("L2"), "Coarse"),
                            Hint(listOf("B"), "Cancel"),
                        )
                    } else {
                        listOf(Hint(listOf("RELEASE A"), "Add note"), Hint(listOf("B"), "Cancel"))
                    }
                } else {
                    listOf(
                        Hint(listOf("A"), "Add / remove note"),
                        Hint(listOf("HOLD A+◀▶"), "Length"),
                        Hint(listOf("X"), "Slide"),
                        Hint(listOf("Y"), "Clear track roll"),
                        Hint(listOf("L2+▲▼"), "Track"),
                        Hint(listOf("START"), "Play / stop"),
                    )
                }

                Screen.SONG -> listOf(
                    Hint(listOf("◀", "▶"), "Bar"),
                    Hint(listOf("▲", "▼"), "Pattern"),
                    Hint(listOf("A"), "Place / edit"),
                    Hint(listOf("X"), "Clear bar"),
                    Hint(listOf("START"), "Play playlist"),
                    Hint(listOf("B"), "Beat"),
                )

                Screen.MIXER -> listOf(
                    Hint(listOf("▲", "▼"), "Track"),
                    Hint(listOf("◀", "▶"), "Level"),
                    Hint(listOf("L2", "+ ◀▶"), "Pan"),
                    Hint(listOf("A"), "Mute"),
                    Hint(listOf("X"), "Solo"),
                    Hint(listOf("Y"), "Reset track"),
                    Hint(listOf("B"), "Beat"),
                )

                Screen.KIT -> listOf(
                    Hint(listOf("◀", "▶"), "Kit"),
                    Hint(listOf("▲", "▼"), "Sound"),
                    Hint(listOf("A"), "Assign"),
                    Hint(listOf("X"), "Import ZIP"),
                    Hint(listOf("Y"), "Kit menu"),
                    Hint(listOf("B"), "Beat"),
                )

                Screen.SETTINGS -> listOf(
                    Hint(listOf("▲", "▼"), "Row"),
                    Hint(listOf("◀", "▶"), "Accent"),
                    Hint(listOf("A"), "Select"),
                    Hint(listOf("B"), "Beat"),
                )

                Screen.BEAT -> beatHints(state)
            }
        }
    }
}

private fun beatHints(state: UiState): List<Hint> {
    val c = state.cursor
    if (state.aHeld) {
        val hasHit = c.focus == Focus.GRID && state.activePattern.hits.getOrNull(c.row)?.getOrNull(c.step) != null
        return if (hasHit) {
            listOf(
                Hint(listOf("A", "▲▼"), "Volume"),
                Hint(listOf("A", "◀▶"), "Pitch"),
                Hint(listOf("L2"), "Coarse"),
                Hint(listOf("B"), "Cancel"),
            )
        } else {
            listOf(Hint(listOf("RELEASE A"), "Add hit"), Hint(listOf("B"), "Cancel"))
        }
    }
    return when (c.focus) {
        Focus.TEMPO -> listOf(
            Hint(listOf("▲", "▼"), "±1 BPM"),
            Hint(listOf("L2", "▲▼"), "±5 BPM"),
            Hint(listOf("◀", "▶"), "Swing field"),
            Hint(listOf("B"), "Grid"),
            Hint(listOf("START"), "Play / stop"),
        )
        Focus.SWING -> listOf(
            Hint(listOf("▲", "▼"), "±1% swing"),
            Hint(listOf("L2", "▲▼"), "±5%"),
            Hint(listOf("◀", "▶"), "BPM field"),
            Hint(listOf("B"), "Grid"),
            Hint(listOf("START"), "Play / stop"),
        )
        Focus.GRID -> listOf(
            Hint(listOf("A"), "Toggle hit"),
            Hint(listOf("HOLD A+D-PAD"), "Edit hit"),
            Hint(listOf("START"), "Play / stop"),
            Hint(listOf("X"), "Kit"),
            Hint(listOf("Y"), "Track"),
            Hint(listOf("SELECT"), "Tabs"),
        )
    }
}

val ROW_MENU_SIZE: Int = ROW_MENU_ITEMS
