package com.beatbox.app

import com.beatbox.app.audio.EngineStatus
import com.beatbox.app.model.Hit
import com.beatbox.app.model.Note
import com.beatbox.app.model.PATTERN_SLOTS
import com.beatbox.app.model.Preset
import com.beatbox.app.model.PresetCodec
import com.beatbox.app.model.ProjectCodec
import com.beatbox.app.model.ProjectFormatException
import com.beatbox.app.model.Projects
import com.beatbox.app.model.ROWS
import com.beatbox.app.model.RowState
import com.beatbox.app.model.STEPS
import com.beatbox.app.model.SoundParams
import com.beatbox.app.ui.Cursor
import com.beatbox.app.ui.EngineUi
import com.beatbox.app.ui.Focus
import com.beatbox.app.ui.PianoCursor
import com.beatbox.app.ui.Screen
import com.beatbox.app.ui.UiState
import com.beatbox.app.ui.hintsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectTest {
    @Test fun v2RoundTripPreservesEverything() {
        var pattern = Projects.emptyPattern()
        pattern = Projects.withCell(pattern, 0, 0, Hit(1.0f, 0, 0))
        pattern = Projects.withCell(pattern, 0, 6, Hit(0.65f, 0, 0))
        pattern = Projects.withCell(pattern, 3, 2, Hit(0.5f, 7, -3))
        pattern = Projects.withCell(pattern, 7, 8, Hit(1.25f, -12, 4))
        pattern = Projects.withNote(pattern, Note(0, 3, 0, 1.0f, false))
        pattern = Projects.withNote(pattern, Note(3, 2, 7, 0.8f, true))
        pattern = Projects.withNote(pattern, Note(8, 4, -5, 1.1f, false))
        val base = Projects.defaultProject()
        val rows = base.rows.toMutableList()
        rows[1] = rows[1].copy(gain = 0.8f, pan = -0.3f, mute = true, solo = true)
        rows[5] = rows[5].copy(params = SoundParams(semitone = -12, trimMs = 40, attackMs = 15, releaseMs = 220, cutoffHz = 1900, drive = 0.45f, reverse = true))
        val patterns = base.patterns.toMutableList()
        patterns[0] = pattern
        patterns[3] = Projects.withCell(Projects.emptyPattern(), 5, 0, Hit())
        val project = base.copy(
            name = "Midnight",
            bpm = 137f,
            swing = 58f,
            rows = rows,
            patterns = patterns,
            song = listOf(0, 0, 3, -1, 0),
        )
        val json = ProjectCodec.toJson(project)
        val back = ProjectCodec.fromJson(json)
        assertEquals(project, back)
        assertTrue(json.contains("\"version\": 3"))
        assertTrue(json.contains("beatbox.project"))
        assertEquals(3, back.patterns[0].notes.size)
        assertEquals(Note(3, 2, 7, 0.8f, true), back.patterns[0].notes[1])
    }

    @Test fun migratesVersionOneProject() {
        // A project saved by Beatbox 1.0.0: six rows, one pattern, no notes/song.
        val v1 = """
            {
              "format": "beatbox.project",
              "version": 1,
              "name": "Old Beat",
              "bpm": 90,
              "swing": 62,
              "rows": [
                {"sound":"kick","gain":0.9,"mute":false},
                {"sound":"snare","gain":0.8,"mute":true},
                {"sound":"clap","gain":1.0,"mute":false},
                {"sound":"hat","gain":0.7,"mute":false},
                {"sound":"ohat","gain":0.6,"mute":false},
                {"sound":"bass","gain":0.5,"mute":false}
              ],
              "pattern": [
                [{"v":1.0,"p":0,"n":0}, null, null, null, null, null, null, null, {"v":0.8,"p":0,"n":0}, null, null, null, null, null, null, null],
                [null, null, null, null, {"v":1.0,"p":0,"n":0}, null, null, null, null, null, null, null, {"v":1.0,"p":0,"n":0}, null, null, null],
                [null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null],
                [null, null, {"v":0.5,"p":0,"n":0}, null, null, null, {"v":0.5,"p":0,"n":0}, null, null, null, {"v":0.5,"p":0,"n":0}, null, null, null, {"v":0.5,"p":0,"n":0}, null],
                [null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null],
                [null, null, null, null, null, null, null, {"v":1.0,"p":-12,"n":0}, null, null, null, null, null, null, null, null]
              ]
            }
        """.trimIndent()
        val p = ProjectCodec.fromJson(v1)
        assertEquals("Old Beat", p.name)
        assertEquals(90f, p.bpm)
        assertEquals(62f, p.swing)
        assertEquals(ROWS, p.rows.size)
        assertEquals(PATTERN_SLOTS, p.patterns.size)
        assertEquals("kick", p.rows[0].soundId)
        assertEquals(0.9f, p.rows[0].gain, 0.0001f)
        assertTrue(p.rows[1].mute)
        // New rows get kit defaults.
        assertEquals("rim", p.rows[6].soundId)
        assertEquals("perc", p.rows[7].soundId)
        assertEquals(SoundParams(), p.rows[0].params)
        // Old pattern lands in slot A.
        assertEquals(Hit(1.0f, 0, 0), p.patterns[0].hits[0][0])
        assertEquals(Hit(0.5f, 0, 0), p.patterns[0].hits[3][2])
        assertEquals(Hit(1.0f, -12, 0), p.patterns[0].hits[5][7])
        assertTrue(p.patterns[0].notes.isEmpty())
        assertTrue(Projects.isPatternEmpty(p.patterns[1]))
        assertTrue(p.song.isEmpty())
    }

    @Test fun rejectsWrongFormatOrVersion() {
        assertThrows(ProjectFormatException::class.java) { ProjectCodec.fromJson("{}") }
        assertThrows(ProjectFormatException::class.java) {
            ProjectCodec.fromJson("""{"format":"beatbox.project","version":99}""")
        }
        assertThrows(ProjectFormatException::class.java) { ProjectCodec.fromJson("not json") }
    }

    @Test fun clampsOutOfRangeValues() {
        val json = """
            {"format":"beatbox.project","version":2,"bpm":999,"swing":10,
             "rows":[{"sound":"kick","gain":5,"pan":-9,"mute":false,"solo":false,
                      "params":{"semitone":80,"trimMs":-5,"attackMs":9999,"releaseMs":-1,"cutoffHz":99999,"drive":3,"reverse":false}}],
             "patterns":[{"hits":[[{"v":9,"p":80,"n":-99}]],"notes":[{"s":2,"l":99,"p":-80,"v":9,"sl":true},{"s":2,"l":1,"p":0,"v":1,"sl":false}]}],
             "song":[2, 99, -5]}
        """.trimIndent()
        val p = ProjectCodec.fromJson(json)
        assertEquals(240f, p.bpm)
        assertEquals(50f, p.swing)
        assertEquals(1.5f, p.rows[0].gain, 0.0001f)
        assertEquals(-1f, p.rows[0].pan, 0.0001f)
        assertEquals(SoundParams.MAX_SEMITONE, p.rows[0].params.semitone)
        assertEquals(0, p.rows[0].params.trimMs)
        assertEquals(SoundParams.MAX_ATTACK_MS, p.rows[0].params.attackMs)
        assertEquals(0, p.rows[0].params.releaseMs)
        assertEquals(SoundParams.MAX_CUTOFF_HZ, p.rows[0].params.cutoffHz)
        assertEquals(1f, p.rows[0].params.drive, 0.0001f)
        assertEquals(Hit(1.5f, 24, -12), p.patterns[0].hits[0][0])
        assertNull(p.patterns[0].hits[1][0])
        // Duplicate start step keeps one note; length is clamped to the bar end.
        assertEquals(1, p.patterns[0].notes.size)
        assertEquals(Note(2, 14, -24, 1.5f, true), p.patterns[0].notes[0])
        // Song entries are clamped to pattern range.
        assertEquals(listOf(2, -1, -1), p.song)
    }

    @Test fun notesStaySortedAndDoNotOverlap() {
        var pat = Projects.emptyPattern()
        pat = Projects.withNote(pat, Note(8, 8, 0, 1f, false))
        pat = Projects.withNote(pat, Note(2, 6, 0, 1f, false))
        pat = Projects.withNote(pat, Note(5, 1, 3, 1f, true))
        // 2..7 truncated by the note at step 5; 8..15 stays.
        assertEquals(listOf(2, 5, 8), pat.notes.map { it.startStep })
        assertEquals(3, pat.notes[0].lengthSteps)
        assertEquals(1, pat.notes[1].lengthSteps)
        assertEquals(8, pat.notes[2].lengthSteps)
        // Removing a note frees the next one's length on re-normalisation.
        val removed = Projects.withoutNote(pat, 5)
        assertEquals(listOf(2, 8), removed.notes.map { it.startStep })
        // Stored lengths are capped at insert time, so removing a neighbour keeps note 1 at 3 steps.
        assertEquals(3, removed.notes[0].lengthSteps)
        // withoutNote on a missing step is a no-op; check editing a note.
        assertEquals(pat, Projects.withoutNote(pat, 4))
        val edited = Projects.withNote(pat, Note(5, 1, 3, 0.5f, false))
        assertEquals(0.5f, edited.notes[1].velocity, 0.0001f)
        assertFalse(edited.notes[1].slide)
    }

    @Test fun soloAndMuteResolveToEffectiveMutes() {
        val base = Projects.defaultRows()
        assertTrue(Projects.soloMutes(base).none { it })
        val withMute = base.toMutableList().also { it[2] = it[2].copy(mute = true) }
        assertTrue(Projects.soloMutes(withMute)[2])
        assertFalse(Projects.soloMutes(withMute)[0])
        val withSolo = base.toMutableList().also { it[1] = it[1].copy(solo = true); it[4] = it[4].copy(solo = true) }
        val mutes = Projects.soloMutes(withSolo)
        assertFalse(mutes[1])
        assertFalse(mutes[4])
        assertTrue(mutes[0])
        assertTrue(mutes[7])
    }

    @Test fun songAndPatternHelpers() {
        val base = Projects.defaultProject()
        var p = Projects.withSong(base, listOf(0, 1, -1))
        assertEquals(listOf(0, 1), p.song) // trailing empty bars trimmed
        p = Projects.withSong(base, listOf(0, 9, -3, 2))
        assertEquals(listOf(0, -1, -1, 2), p.song)
        assertTrue(Projects.songHasContent(p))
        assertFalse(Projects.songHasContent(Projects.withSong(base, listOf(-1, -1))))
        assertEquals(-1, Projects.songSlot(p, 10))

        var pat = Projects.emptyPattern()
        pat = Projects.withCell(pat, 6, 3, Hit())
        pat = Projects.withNote(pat, Note(0, 1, 0, 1f, false))
        val p2 = Projects.withPattern(p, 2, pat)
        assertEquals(1, Projects.hitCount(p2.patterns[2]))
        assertEquals(1, p2.patterns[2].notes.size)
        assertEquals(0, Projects.hitCount(p.patterns[2]))
        val cleared = Projects.withPattern(p2, 2, Projects.withRowCleared(pat, 6))
        assertEquals(0, Projects.hitCount(cleared.patterns[2]))
        val row = cleared.rows[6].copy(params = SoundParams(drive = 0.5f))
        assertEquals(0.5f, Projects.withRow(cleared, 6, row).rows[6].params.drive, 0.0001f)
    }

    @Test fun perTrackNotesAreIndependent() {
        var pat = Projects.emptyPattern()
        pat = Projects.withNote(pat, Note(0, 8, 0, 1f, false, row = 5))
        pat = Projects.withNote(pat, Note(0, 8, 3, 1f, false, row = 0))
        // Notes on different tracks never truncate each other.
        assertEquals(2, pat.notes.size)
        assertEquals(8, Projects.noteAt(pat, 0, 5)!!.lengthSteps)
        assertEquals(3, Projects.noteAt(pat, 0, 0)!!.semis)
        assertEquals(listOf(0, 5), Projects.noteRows(pat))
        assertEquals(1, Projects.notesForRow(pat, 0).size)
        assertEquals(1, Projects.notesForRow(pat, 5).size)
        // Same-track overlap still truncates that track only.
        pat = Projects.withNote(pat, Note(2, 4, 0, 1f, false, row = 0))
        assertEquals(2, Projects.noteAt(pat, 0, 0)!!.lengthSteps)
        assertEquals(8, Projects.noteAt(pat, 0, 5)!!.lengthSteps)
        // Removing by (step, row) leaves the other track untouched.
        val removed = Projects.withoutNote(pat, 0, 0)
        assertEquals(2, removed.notes.size)
        assertEquals(8, Projects.noteAt(removed, 0, 5)!!.lengthSteps)
        assertNull(Projects.noteAt(removed, 0, 0))
        // Out-of-range rows clamp into 0..7.
        val clamped = Projects.normalizeNotes(listOf(Note(1, 1, 0, 1f, false, row = 99)))
        assertEquals(7, clamped[0].row)
    }

    @Test fun versionTwoProjectNotesDefaultTo808Row() {
        val v2 = """
            {"format":"beatbox.project","version":2,"name":"V2","bpm":120,"swing":50,
             "rows":[{"sound":"kick","gain":1,"pan":0,"mute":false,"solo":false}],
             "patterns":[{"hits":[[{"v":1,"p":0,"n":0}]],"notes":[{"s":1,"l":2,"p":3,"v":1,"sl":true}]}],
             "song":[0]}
        """.trimIndent()
        val p = ProjectCodec.fromJson(v2)
        assertEquals(1, p.patterns[0].notes.size)
        assertEquals(Note(1, 2, 3, 1f, true, row = 5), p.patterns[0].notes[0])
        // Saving upgrades to version 3 and keeps the row.
        val upgraded = ProjectCodec.fromJson(ProjectCodec.toJson(p))
        assertEquals(5, upgraded.patterns[0].notes[0].row)
        assertTrue(ProjectCodec.toJson(p).contains("\"version\": 3"))
    }

    @Test fun presetCodecRoundTrip() {
        val params = SoundParams(semitone = 7, trimMs = 120, attackMs = 35, releaseMs = 400, cutoffHz = 2800, drive = 0.6f, reverse = true)
        val json = PresetCodec.toJson(Preset("Deep Tom", params))
        val back = PresetCodec.fromJson(json)
        assertEquals("Deep Tom", back.name)
        assertEquals(params, back.params)
        assertThrows(com.beatbox.app.model.PresetFormatException::class.java) { PresetCodec.fromJson("{}") }
    }

    @Test fun hintsReflectEveryScreenAndShiftLayer() {
        val ready = EngineUi.Ready(EngineStatus(2, 48000, 192, 0, 12, 0, 384, 0))
        var s = UiState(project = Projects.defaultProject(), engine = ready)
        assertTrue(hintsFor(s).any { it.label == "Toggle hit" })
        s = s.copy(l2Held = true)
        assertTrue(hintsFor(s).any { it.label == "Undo" })
        assertTrue(hintsFor(s).any { it.label == "Copy pattern" })
        assertTrue(hintsFor(s).any { it.label == "Playlist mode" })
        s = s.copy(l2Held = false, aHeld = true, cursor = Cursor(0, 0, Focus.GRID))
        assertTrue(hintsFor(s).any { it.label == "Add hit" })
        val withHit = s.copy(project = Projects.defaultProject().let { p -> p.copy(patterns = p.patterns.toMutableList().also { it[0] = Projects.withCell(it[0], 0, 0, Hit()) }) })
        assertTrue(hintsFor(withHit).any { it.label == "Volume" })
        assertTrue(hintsFor(withHit).any { it.label == "Pitch" })
        s = s.copy(aHeld = false, screen = Screen.PADS)
        assertTrue(hintsFor(s).any { it.label == "Hit pads" })
        s = s.copy(screen = Screen.SOUND, l2Held = true)
        assertTrue(hintsFor(s).any { it.label == "Load preset" })
        s = s.copy(l2Held = false, screen = Screen.PIANO, aHeld = true, pianoCursor = PianoCursor(0, 0))
        assertTrue(hintsFor(s).any { it.label == "Add note" })
        s = s.copy(aHeld = false, screen = Screen.MIXER)
        assertTrue(hintsFor(s).any { it.label == "Solo" })
        s = s.copy(screen = Screen.SONG)
        assertTrue(hintsFor(s).any { it.label == "Clear bar" })
        assertTrue(hintsFor(s).any { it.label == "Play playlist" })
        s = s.copy(screen = Screen.KIT)
        assertTrue(hintsFor(s).any { it.label == "Import ZIP" })
        assertTrue(hintsFor(s).any { it.label == "Kit menu" })
        s = s.copy(screen = Screen.SETTINGS)
        assertTrue(hintsFor(s).any { it.label == "Accent" })
        s = s.copy(screen = Screen.BEAT, engine = EngineUi.Error("x", -1))
        assertTrue(hintsFor(s).any { it.label == "Retry audio" })
    }
}
