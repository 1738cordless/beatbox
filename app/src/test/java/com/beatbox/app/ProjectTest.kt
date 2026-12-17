package com.beatbox.app

import com.beatbox.app.model.Hit
import com.beatbox.app.model.ProjectCodec
import com.beatbox.app.model.ProjectFormatException
import com.beatbox.app.model.Projects
import com.beatbox.app.model.ROWS
import com.beatbox.app.model.STEPS
import com.beatbox.app.ui.EngineUi
import com.beatbox.app.ui.Focus
import com.beatbox.app.ui.Cursor
import com.beatbox.app.ui.Screen
import com.beatbox.app.ui.UiState
import com.beatbox.app.ui.hintsFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectTest {
    @Test fun jsonRoundTripPreservesEverything() {
        var pattern = Projects.emptyPattern()
        pattern = Projects.withCell(pattern, 0, 0, Hit(1.0f, 0, 0))
        pattern = Projects.withCell(pattern, 0, 6, Hit(0.65f, 0, 0))
        pattern = Projects.withCell(pattern, 3, 2, Hit(0.5f, 7, -3))
        pattern = Projects.withCell(pattern, 5, 8, Hit(1.25f, -12, 4))
        val base = Projects.defaultProject()
        val project = base.copy(
            name = "Midnight",
            bpm = 137f,
            swing = 58f,
            rows = base.rows.toMutableList().also { it[1] = it[1].copy(gain = 0.8f, mute = true) },
            pattern = pattern,
        )
        val json = ProjectCodec.toJson(project)
        val back = ProjectCodec.fromJson(json)
        assertEquals(project, back)
        assertTrue(json.contains("\"version\": 1"))
        assertTrue(json.contains("beatbox.project"))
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
            {"format":"beatbox.project","version":1,"bpm":999,"swing":10,
             "rows":[{"sound":"kick","gain":5,"mute":false}],
             "pattern":[[{"v":9,"p":80,"n":-99}]]}
        """.trimIndent()
        val p = ProjectCodec.fromJson(json)
        assertEquals(240f, p.bpm)
        assertEquals(50f, p.swing)
        assertEquals(2f, p.rows[0].gain)
        assertEquals(ROWS, p.rows.size)
        assertEquals(STEPS, p.pattern[0].size)
        assertEquals(Hit(1.5f, 24, -12), p.pattern[0][0])
        assertNull(p.pattern[1][0])
    }

    @Test fun emptyAndDefaultPatternsHaveFixedShape() {
        val p = Projects.defaultProject()
        assertEquals(ROWS, p.pattern.size)
        assertTrue(p.pattern.all { it.size == STEPS })
        assertEquals(6, p.rows.map { it.soundId }.distinct().size)
        assertEquals(Projects.DEFAULT_SOUND_IDS, p.rows.map { it.soundId })
    }

    @Test fun patternEditsDoNotMutateOriginal() {
        val a = Projects.emptyPattern()
        val b = Projects.withCell(a, 2, 5, Hit())
        assertNull(a[2][5])
        assertEquals(Hit(), b[2][5])
        val c = Projects.withRowCleared(b, 2)
        assertEquals(1, Projects.hitCount(b))
        assertEquals(0, Projects.hitCount(c))
    }

    @Test fun hintsReflectContext() {
        val ready = EngineUi.Ready(com.beatbox.app.audio.EngineStatus(2, 48000, 192, 1, 2, 0, 384, 0))
        var s = UiState(project = Projects.defaultProject(), engine = ready)
        assertTrue(hintsFor(s).any { it.label == "Toggle hit" })
        s = s.copy(l2Held = true)
        assertTrue(hintsFor(s).any { it.label == "Undo" })
        assertTrue(hintsFor(s).any { it.label == "Copy" })
        s = s.copy(l2Held = false, aHeld = true, cursor = Cursor(0, 0, Focus.GRID))
        assertTrue(hintsFor(s).any { it.label == "Add hit" })
        val withHit = s.copy(project = Projects.defaultProject().let { p -> p.copy(pattern = Projects.withCell(p.pattern, 0, 0, Hit())) })
        assertTrue(hintsFor(withHit).any { it.label == "Volume" })
        assertTrue(hintsFor(withHit).any { it.label == "Pitch" })
        s = s.copy(aHeld = false, screen = Screen.KIT)
        assertTrue(hintsFor(s).any { it.label == "Import WAV" })
        s = s.copy(screen = Screen.BEAT, engine = EngineUi.Error("x", -1))
        assertTrue(hintsFor(s).any { it.label == "Retry audio" })
    }
}
