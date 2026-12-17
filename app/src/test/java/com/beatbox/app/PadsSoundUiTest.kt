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
class PadsSoundUiTest {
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
    fun padsRecordRepeatSoundEditorAndPresets() {
        waitReady()

        val A = ControllerMapper.KEY_BUTTON_A
        val B = ControllerMapper.KEY_BUTTON_B
        val X = ControllerMapper.KEY_BUTTON_X
        val Y = ControllerMapper.KEY_BUTTON_Y
        val UP = ControllerMapper.KEY_DPAD_UP
        val DOWN = ControllerMapper.KEY_DPAD_DOWN
        val LEFT = ControllerMapper.KEY_DPAD_LEFT
        val RIGHT = ControllerMapper.KEY_DPAD_RIGHT
        val L1 = ControllerMapper.KEY_BUTTON_L1
        val R1 = ControllerMapper.KEY_BUTTON_R1
        val L2 = ControllerMapper.KEY_BUTTON_L2
        val R2 = ControllerMapper.KEY_BUTTON_R2
        val START = ControllerMapper.KEY_BUTTON_START

        // ---------------- PADS ----------------
        tap(R2)
        waitForText("BANK A")
        waitForText("PADS")
        // Bank A: each pad fires its row on press.
        tap(UP)
        assertEquals(0, fake.triggeredRows.last().first)
        tap(A)
        assertEquals(4, fake.triggeredRows.last().first)
        tap(Y)
        assertEquals(7, fake.triggeredRows.last().first)
        // Bank B (L2 held): pads fire library sounds beyond the rows (native id 8 = tom).
        down(L2)
        settle()
        waitForText("BANK B")
        val soundsBefore = fake.triggeredSounds.size
        tap(UP)
        assertTrue(fake.triggeredSounds.size > soundsBefore)
        assertEquals(8, fake.triggeredSounds.last())
        up(L2)
        settle()
        tap(UP)
        assertEquals(0, fake.triggeredRows.last().first)

        // Record-arm while playing: a pad hit lands on the current step.
        tap(START)
        waitForText("PLAYING")
        tap(L1)
        waitForText("● REC ARMED")
        rule.runOnUiThread { fake.step = 6 }
        tap(A) // pad 4 -> row 4 (ohat)
        assertTrue("recorded hit on current step", fake.hasHit(4, 6))
        tap(L1)
        // Repeat: hold R1 and a pad -> engine note repeat until release.
        down(R1)
        settle()
        waitForText("REPEAT")
        down(A)
        settle()
        assertTrue(fake.rowRepeats[4])
        assertTrue(fake.repeatLog.contains(4))
        up(A)
        settle()
        assertFalse("repeat stops on pad release", fake.rowRepeats[4])
        up(R1)
        settle()
        tap(START)
        waitForText("STOPPED")

        shot("pads")

        // R2 exits pad mode back to the Beat screen.
        tap(R2)
        waitForText("Toggle hit")

        // ---------------- SOUND ----------------
        tap(R1) // BEAT -> SOUND
        waitForText("ROW 1 OF 8")
        waitForText("KEY & TONE", substring = true)
        waitForText("PITCH")
        waitForText("0 st C")
        // Fine pitch: +1 st (key shows note name too)
        tap(RIGHT)
        assertEquals(1, fake.rowParams[0][0])
        waitForText("+1 st C#")
        tap(RIGHT)
        assertEquals(2, fake.rowParams[0][0])
        waitForText("+2 st D")
        // Coarse pitch with L2: -12 -> -10 st
        down(L2)
        settle()
        tap(LEFT)
        up(L2)
        settle()
        assertEquals(-10, fake.rowParams[0][0])
        // Next parameter: TRIM, +10 ms
        tap(DOWN)
        waitForText("TRIM")
        tap(RIGHT)
        assertEquals(10, fake.rowParams[0][1])
        waitForText("10 ms")
        // A moves to the next row.
        tap(A)
        waitForText("ROW 2 OF 8")
        waitForText("SNARE")
        // X previews the row.
        val rowsBefore = fake.triggeredRows.size
        tap(X)
        assertTrue(fake.triggeredRows.size > rowsBefore)
        assertEquals(1, fake.triggeredRows.last().first)

        // Save current row params as a preset through the name editor.
        val paramsBeforeSave = fake.rowParams[1].copyOf()
        tap(Y)
        waitForText("PRESET NAME")
        tap(START)
        waitForText("Preset \"Preset 01\" saved")

        shot("sound")

        // Change the row, then load the stored preset back with L2+Y.
        tap(UP) // TRIM -> PITCH
        tap(RIGHT) // PITCH +1 on row 2
        assertEquals(paramsBeforeSave[0] + 1, fake.rowParams[1][0])
        down(L2)
        settle()
        tap(Y)
        up(L2)
        settle()
        waitForText("PRESETS")
        waitForText("Preset 01")
        tap(A)
        waitForText("Preset \"Preset 01\" → SNARE")
        assertEquals(paramsBeforeSave[0], fake.rowParams[1][0])
    }

}
