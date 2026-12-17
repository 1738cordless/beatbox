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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.Test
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
class RollSongMixUiTest {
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

    /** Hardware Back button opens the project menu. */
    private fun back() {
        val t = SystemClock.uptimeMillis()
        rule.runOnUiThread {
            rule.activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0))
            rule.activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0))
        }
        settle()
    }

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


    /** Waits until the fake engine is ready and the Beat grid accepts input. */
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
        waitFor("engine ready") {
            rule.onAllNodesWithText("Toggle hit").fetchSemanticsNodes().isNotEmpty()
        }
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

    @Test
    fun pianoRollSongArrangementAndMixer() {
        waitReady()

        val A = ControllerMapper.KEY_BUTTON_A
        val UP = ControllerMapper.KEY_DPAD_UP
        val DOWN = ControllerMapper.KEY_DPAD_DOWN
        val LEFT = ControllerMapper.KEY_DPAD_LEFT
        val RIGHT = ControllerMapper.KEY_DPAD_RIGHT
        val R1 = ControllerMapper.KEY_BUTTON_R1
        val L2 = ControllerMapper.KEY_BUTTON_L2
        val START = ControllerMapper.KEY_BUTTON_START
        val SELECT = ControllerMapper.KEY_BUTTON_SELECT
        val X = ControllerMapper.KEY_BUTTON_X
        val Y = ControllerMapper.KEY_BUTTON_Y

        // A kick hit so pattern A has content for the song arrangement.
        tap(A)
        if (!fake.hasHit(0, 0)) tap(A)
        assertTrue(fake.hasHit(0, 0))

        // ---------------- PLAYLIST (BEAT -> SOUND -> 808 ROLL -> PLAYLIST) ----------------
        move(R1, 3)
        waitForText("PLAYLIST")
        waitForText("BARS", substring = true)
        waitForText("BAR 01 EMPTY", substring = true)
        tap(A) // place the active pattern (A) on bar 1
        waitForText("Pattern A placed on bar 1")
        assertTrue(fake.songOrder.contentEquals(intArrayOf(0)))
        tap(RIGHT)
        tap(DOWN) // bar 2 -> pattern A
        tap(DOWN) // bar 2 -> pattern B
        assertTrue(fake.songOrder.contentEquals(intArrayOf(0, 1)))
        tap(Y) // clear the playlist
        waitForText("Playlist cleared")
        assertEquals(0, fake.songOrder.size)
        // Rebuild a two-bar playlist (A, A).
        tap(LEFT)
        tap(A)
        tap(RIGHT)
        tap(A)
        assertTrue(fake.songOrder.contentEquals(intArrayOf(0, 0)))
        waitForText("Pattern A placed on bar 2")
        // ▼ on a bar cycles its pattern; A on a filled bar selects it for editing; X clears the bar.
        tap(DOWN) // bar 2 -> pattern B
        assertTrue(fake.songOrder.contentEquals(intArrayOf(0, 1)))
        tap(A) // selects pattern B for editing (song unchanged)
        waitForText("Editing pattern B", substring = true)
        assertTrue(fake.songOrder.contentEquals(intArrayOf(0, 1)))
        tap(X) // clear bar 2
        waitForText("Bar 2 cleared")
        assertTrue(fake.songOrder.contentEquals(intArrayOf(0)))
        tap(A) // empty bar -> places the active pattern (now B) -> (A, B)
        waitForText("Pattern B placed on bar 2")
        assertTrue(fake.songOrder.contentEquals(intArrayOf(0, 1)))

        // START on the Playlist screen plays the arrangement from bar 1.
        tap(START)
        assertTrue(fake.songMode)
        assertTrue(fake.playingNow)
        waitForText("PLAYLIST PLAYBACK")
        shot("song")
        tap(START) // stops
        assertFalse(fake.playingNow)

        // Export renders the playlist once instead of a 4-bar pattern loop.
        back()
        waitForText("Export WAV")
        move(DOWN, 5)
        tap(A)
        waitForText("Exported WAV")
        assertEquals(1, fake.offlineCalls)
        assertEquals(1, fake.lastOfflineLoops)
        waitForText("2 bars (song)", substring = true)
        tap(A)

        // Back to pattern mode with L2+Start.
        down(L2)
        tap(START)
        up(L2)
        settle()
        waitForText("Pattern mode", substring = true)
        assertFalse(fake.songMode)

        // ---------------- MIXER (SONG -> MIXER) ----------------
        tap(R1)
        waitForText("Solo")
        // The playlist block-selection left pattern B active; switch back to pattern A (L2+▲).
        down(L2)
        tap(UP)
        up(L2)
        settle()
        assertEquals(0, fake.activePattern)
        tap(RIGHT) // row 1 gain +0.05
        assertEquals(1.05f, fake.rowGains[0], 0.001f)
        waitForText("1.05")
        tap(DOWN) // row 2 (snare)
        tap(A) // mute
        assertTrue(fake.rowMutes[1])
        waitForText("MUTE")
        tap(A) // unmute again
        assertFalse(fake.rowMutes[1])
        tap(X) // solo row 2 (mutes everything else)
        assertFalse(fake.rowMutes[1])
        assertTrue(fake.rowMutes[0])
        waitForText("SOLO")
        down(L2)
        settle()
        tap(RIGHT) // pan +0.1 with L2
        up(L2)
        settle()
        assertEquals(0.1f, fake.rowPans[1], 0.001f)
        waitForText("R 10%")
        shot("mixer")
        tap(Y) // reset row 2
        assertEquals(1f, fake.rowGains[1], 0.001f)
        assertEquals(0f, fake.rowPans[1], 0.001f)
        assertFalse(fake.rowMutes[1])
        assertFalse(fake.rowMutes[0])

        // ---------------- PIANO ROLL (MIXER -> KIT -> SETTINGS -> BEAT -> SOUND -> PIANO) ----------------
        move(R1, 5)
        waitForText("808 ROLL", substring = true)
        waitForText("STEP 01/16")
        // Add a note on step 1 at semitone 0.
        tap(A)
        waitFor("note added") { fake.noteCount(0) == 1 }
        var notes = fake.patternNotes[0]!!
        assertEquals(0, notes[0])       // start tick
        assertEquals(24, notes[1])      // 1 step long
        assertEquals(0, notes[2])       // semis
        assertEquals(0, notes[3])       // no slide
        assertEquals(1000, notes[4])    // velocity 1.0
        // Hold A + Right x2 (length 3 steps) + Up (velocity 1.05).
        down(A)
        tap(RIGHT)
        tap(RIGHT)
        tap(UP)
        up(A)
        settle()
        notes = fake.patternNotes[0]!!
        assertEquals(72, notes[1])
        assertEquals(1050, notes[4])
        assertEquals(5, notes[5]) // track row (default 808 row)
        // Move to step 2, pitch up 2 semitones, add a second note.
        tap(RIGHT)
        tap(UP)
        tap(UP)
        tap(A)
        waitFor("second note") { fake.noteCount(0) == 2 }
        notes = fake.patternNotes[0]!!
        assertEquals(2, notes.size / 6)
        assertEquals(24, notes[6])      // starts at step 2
        assertEquals(2, notes[8])       // +2 semitones
        // X toggles slide on the note under the cursor.
        tap(X)
        waitForText("Slide on")
        notes = fake.patternNotes[0]!!
        assertEquals(1, notes[6 + 3])
        shot("piano")
        // A removes the note under the cursor.
        tap(A)
        waitFor("note removed") { fake.noteCount(0) == 1 }
        // Y clears the roll.
        tap(Y)
        waitForText("Roll cleared", substring = true)
        assertEquals(0, fake.noteCount(0))
    }
}
