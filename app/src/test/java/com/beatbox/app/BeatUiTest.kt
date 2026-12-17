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
class BeatUiTest {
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
        down(code)
        up(code)
        settle()
    }

    private fun move(code: Int, times: Int) {
        repeat(times) { tap(code) }
    }

    /** Hardware Back button (the handheld's dedicated back key). */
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
        // First-run Quick start card covers the screen; dismiss it with A.
        if (rule.onAllNodesWithText("Quick start").fetchSemanticsNodes().isNotEmpty()) {
            tap(ControllerMapper.KEY_BUTTON_A)
            settle()
        }
        waitFor("engine ready") {
            fake.soundLoads >= 10 && (0 until 8).all { fake.rowSounds[it] >= 0 } &&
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
    fun controllerBuildsPlaysSavesAndExportsBeat() {
        waitReady()

        val A = ControllerMapper.KEY_BUTTON_A
        val UP = ControllerMapper.KEY_DPAD_UP
        val DOWN = ControllerMapper.KEY_DPAD_DOWN
        val LEFT = ControllerMapper.KEY_DPAD_LEFT
        val RIGHT = ControllerMapper.KEY_DPAD_RIGHT

        // --- add and remove a hit with A ---
        tap(A)
        assertTrue(fake.hasHit(0, 0))
        assertTrue("preview fires on press", fake.triggeredRows.any { it.first == 0 })
        tap(A)
        assertFalse(fake.hasHit(0, 0))
        assertEquals(0, fake.hitCount())

        // --- build a kick / snare pattern ---
        tap(A)                      // kick 0
        move(RIGHT, 8)
        tap(A)                      // kick 8
        tap(DOWN)                   // row 1 (snare)
        move(LEFT, 4)               // step 4
        tap(A)                      // snare 4
        move(RIGHT, 8)              // step 12
        tap(A)                      // snare 12
        assertEquals(4, fake.hitCount())
        assertTrue(fake.hasHit(0, 0) && fake.hasHit(0, 8) && fake.hasHit(1, 4) && fake.hasHit(1, 12))

        // --- hold A + D-pad edits the selected hit without toggling it ---
        down(A)
        down(UP); up(UP)
        down(UP); up(UP)
        down(RIGHT); up(RIGHT)
        up(A)
        settle()
        assertEquals(1.10f, fake.patternOf(0)[1 * 16 + 12], 0.001f)
        assertEquals(1, fake.patternSemis[0]!![1 * 16 + 12])
        assertTrue("held edit must not toggle the hit off", fake.hasHit(1, 12))
        assertEquals(4, fake.hitCount())

        // --- start / stop ---
        tap(ControllerMapper.KEY_BUTTON_START)
        assertTrue(fake.playingNow)
        waitForText("PLAYING")
        tap(ControllerMapper.KEY_BUTTON_START)
        assertFalse(fake.playingNow)
        waitForText("STOPPED")

        // --- tempo / swing via the top strip: ▲▼ changes the value, ◀▶ moves between fields ---
        tap(UP)                     // row 0
        tap(UP)                     // BPM field
        tap(UP)
        assertEquals(141f, fake.currentTempo, 0.001f)
        tap(UP)
        assertEquals(142f, fake.currentTempo, 0.001f)
        waitForText("142 BPM")
        tap(RIGHT)                  // ◀▶ moves to the SWING field
        tap(UP)                     // ▲ raises swing
        assertEquals(51f, fake.currentSwing, 0.001f)
        waitForText("51%")
        tap(DOWN)                   // ▼ lowers swing back to 50
        assertEquals(50f, fake.currentSwing, 0.001f)
        tap(LEFT)                   // back to BPM
        tap(DOWN)
        tap(DOWN)
        assertEquals(140f, fake.currentTempo, 0.001f)
        down(ControllerMapper.KEY_BUTTON_L2)
        tap(UP)
        up(ControllerMapper.KEY_BUTTON_L2)
        settle()
        assertEquals(145f, fake.currentTempo, 0.001f)   // L2 = coarse ±5
        down(ControllerMapper.KEY_BUTTON_L2)
        tap(DOWN)
        up(ControllerMapper.KEY_BUTTON_L2)
        settle()
        assertEquals(140f, fake.currentTempo, 0.001f)
        tap(ControllerMapper.KEY_BUTTON_B) // B leaves the field, back to the grid
        waitForText("Toggle hit")

        // --- pattern switching on the L2 layer ---
        down(ControllerMapper.KEY_BUTTON_L2)
        tap(DOWN)                   // pattern B
        up(ControllerMapper.KEY_BUTTON_L2)
        settle()
        waitForText("Pattern B")
        assertEquals(1, fake.activePattern)
        assertEquals(0, fake.hitCount(1))
        down(ControllerMapper.KEY_BUTTON_L2)
        tap(UP)                     // back to pattern A
        up(ControllerMapper.KEY_BUTTON_L2)
        settle()
        assertEquals(0, fake.activePattern)
        assertEquals(4, fake.hitCount(0))
        assertTrue(fake.hasHit(0, 0, 0))

        shot("beat")

        // --- change the sound on a row through the kit screen ---
        tap(ControllerMapper.KEY_BUTTON_X)
        waitForText("KIT & SOUNDS")
        val previewsBefore = fake.triggeredSounds.size
        tap(DOWN)                   // snare preview
        assertTrue("kit cursor previews sounds", fake.triggeredSounds.size > previewsBefore)
        tap(A)                      // assign snare to row 0
        waitForText("KICK → SNARE")
        waitFor("back on beat") { rule.onAllNodesWithText("Toggle hit").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, fake.rowSounds[0]) // native id 1 = snare

        // --- row menu: mute and unmute ---
        tap(ControllerMapper.KEY_BUTTON_Y)
        waitForText("SNARE ROW")
        tap(DOWN)                   // Mute row
        tap(A)
        assertTrue(fake.rowMutes[0])
        waitForText("SNARE muted")
        tap(ControllerMapper.KEY_BUTTON_Y)
        waitForText("SNARE ROW")
        tap(DOWN)                   // Unmute row
        tap(A)
        assertFalse(fake.rowMutes[0])

        // --- B never opens the menu; the handheld Back button does ---
        tap(ControllerMapper.KEY_BUTTON_B)
        settle()
        assertTrue("B must not open the project menu", rule.onAllNodesWithText("Save as…").fetchSemanticsNodes().isEmpty())
        back()
        waitForText("Save as…")
        tap(A)                      // Save (no name yet -> name editor)
        waitForText("PROJECT NAME")
        tap(ControllerMapper.KEY_BUTTON_START)
        waitForText("Saved \"Beat 01\"")
        val app = rule.activity.application
        val projectFiles = File(app.filesDir, "projects").listFiles()?.filter { it.name.endsWith(".json") } ?: emptyList()
        assertTrue("project json written", projectFiles.isNotEmpty())

        // --- export WAV (project menu opens with the Back button) ---
        back()
        waitForText("Export WAV")
        move(DOWN, 5)
        tap(A)
        waitForText("Exported WAV")
        assertEquals(1, fake.offlineCalls)
        assertEquals(4, fake.lastOfflineLoops)
        val exports = File(app.filesDir, "exports").listFiles()?.filter { it.name.endsWith(".wav") } ?: emptyList()
        assertTrue("wav export written: $exports", exports.isNotEmpty())
        assertTrue(exports.first().length() > 40_000)
        shot("export")
        tap(A)                      // close result

        // --- undo / redo on the L2 layer ---
        down(ControllerMapper.KEY_BUTTON_L2)
        tap(ControllerMapper.KEY_BUTTON_B)
        up(ControllerMapper.KEY_BUTTON_L2)
        settle()
        waitForText("Undo")
        down(ControllerMapper.KEY_BUTTON_L2)
        tap(ControllerMapper.KEY_BUTTON_A)
        up(ControllerMapper.KEY_BUTTON_L2)
        settle()
        waitForText("Redo")
    }
}
