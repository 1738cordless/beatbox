package com.beatbox.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import com.beatbox.app.audio.AudioEngine
import com.beatbox.app.input.ControllerMapper
import com.beatbox.app.ui.BeatboxViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w852dp-h393dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PerTrackRollUiTest {
    private val fake = FakeEngine().also { e -> BeatboxViewModel.engineFactory = { e } }

    private val rule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(CleanAppDataRule()).around(rule)

    @After
    fun tearDown() {
        BeatboxViewModel.engineFactory = { AudioEngine() }
    }

    private fun down(code: Int, repeat: Int = 0) {
        val t = SystemClock.uptimeMillis()
        rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, repeat)) }
    }

    private fun up(code: Int) {
        val t = SystemClock.uptimeMillis()
        rule.runOnUiThread { rule.activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0)) }
    }

    private fun settle() {
        ShadowLooper.idleMainLooper()
        rule.waitForIdle()
    }

    private fun tap(code: Int) {
        down(code); up(code); settle()
    }

    private fun move(code: Int, times: Int) = repeat(times) { tap(code) }

    private fun waitForText(text: String, substring: Boolean = false, timeoutMs: Long = 8000) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper()
            rule.waitForIdle()
            if (rule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(25)
        }
        throw AssertionError("Timed out waiting for text: $text\n" + rule.onRoot().printToString(maxDepth = 8))
    }

    private fun waitFor(what: String, timeoutMs: Long = 8000, cond: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper()
            rule.waitForIdle()
            if (cond()) return
            Thread.sleep(25)
        }
        throw AssertionError("Timed out waiting for: $what")
    }

    private fun shot(name: String) {
        settle()
        var captured: Bitmap? = null
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val w = if (view.width > 0) view.width else 1704
            val h = if (view.height > 0) view.height else 786
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bmp))
            captured = bmp
        }
        val dir = File("build/screenshots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { out -> captured!!.compress(Bitmap.CompressFormat.PNG, 100, out) }
    }

    private fun waitReady() {
        waitForText("STOPPED")
        waitFor("engine ready") {
            fake.soundLoads >= 10 && (0 until 8).all { fake.rowSounds[it] >= 0 } &&
                (rule.onAllNodesWithText("Quick start").fetchSemanticsNodes().isNotEmpty() ||
                    rule.onAllNodesWithText("Toggle hit").fetchSemanticsNodes().isNotEmpty())
        }
        if (rule.onAllNodesWithText("Quick start").fetchSemanticsNodes().isNotEmpty()) {
            tap(ControllerMapper.KEY_BUTTON_A)
            settle()
        }
        waitFor("engine ready") { rule.onAllNodesWithText("Toggle hit").fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun everyTrackHasItsOwnPianoRoll() {
        waitReady()

        val A = ControllerMapper.KEY_BUTTON_A
        val Y = ControllerMapper.KEY_BUTTON_Y
        val L2 = ControllerMapper.KEY_BUTTON_L2
        val LEFT = ControllerMapper.KEY_DPAD_LEFT
        val RIGHT = ControllerMapper.KEY_DPAD_RIGHT
        val UP = ControllerMapper.KEY_DPAD_UP
        val DOWN = ControllerMapper.KEY_DPAD_DOWN
        val R1 = ControllerMapper.KEY_BUTTON_R1

        // BEAT -> SOUND -> PIANO ROLL
        move(R1, 2)
        waitForText("PIANO ROLL")
        waitForText("STEP 01/16")
        // Default roll track is row 6 (index 5) = 808.
        waitForText("808 ROLL", substring = true)

        // Add a note on the 808 track.
        tap(A)
        waitFor("note on 808 track") { fake.noteCount(0) == 1 }
        var notes = fake.patternNotes[0]!!
        assertEquals(6, notes.size)
        assertEquals(5, notes[5]) // row 5

        // L2 + ▲ switches the roll to the previous track (row 5 = index 4, OP HAT).
        down(L2)
        tap(UP)
        up(L2)
        settle()
        waitForText("Roll track 5", substring = true)
        shot("roll-track")

        // The roll is now empty for this track: move to step 2 and add a note.
        move(RIGHT, 2)
        tap(A)
        waitFor("note on track 5") { fake.noteCount(0) == 2 }
        notes = fake.patternNotes[0]!!
        assertEquals(12, notes.size)
        // Records are sorted by track: row 4 note comes first, row 5 note second.
        assertEquals(48, notes[0]) // step 2 start tick on track 5
        assertEquals(4, notes[5])  // row index 4
        assertEquals(0, notes[6])  // 808 note start still untouched
        assertEquals(5, notes[11]) // row index 5

        // Preview triggered the selected track.
        assertEquals(4, fake.triggeredRows.last().first)

        // Y clears only the current track's roll.
        tap(Y)
        waitForText("Roll cleared", substring = true)
        waitFor("only track 5 cleared") { fake.noteCount(0) == 1 }
        notes = fake.patternNotes[0]!!
        assertEquals(5, notes[5])

        // Back to row 6 with L2 + ▼: the 808 note is still there, A removes it.
        down(L2)
        tap(DOWN)
        up(L2)
        settle()
        waitForText("Roll track 6", substring = true)
        move(LEFT, 2)
        tap(A)
        waitFor("808 note removed") { fake.noteCount(0) == 0 }
    }
}
