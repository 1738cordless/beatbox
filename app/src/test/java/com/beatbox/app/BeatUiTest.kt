package com.beatbox.app

import android.app.Application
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

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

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

    @Test
    fun controllerBuildsPlaysSavesAndExportsBeat() {
        waitForText("STOPPED")
        waitFor("engine sounds loaded") { fake.soundLoads >= 6 && fake.rowSounds.all { it >= 0 } }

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
        assertEquals(1.10f, fake.pattern[1 * 16 + 12], 0.001f)
        assertEquals(1, fake.semis[1 * 16 + 12])
        assertTrue("held edit must not toggle the hit off", fake.hasHit(1, 12))
        assertEquals(4, fake.hitCount())

        // --- start / stop ---
        tap(ControllerMapper.KEY_BUTTON_START)
        assertTrue(fake.playingNow)
        waitForText("PLAYING")
        tap(ControllerMapper.KEY_BUTTON_START)
        assertFalse(fake.playingNow)
        waitForText("STOPPED")

        // --- tempo via the top strip ---
        tap(UP)                     // row 0
        tap(UP)                     // TEMPO field
        move(RIGHT, 2)
        assertEquals(142f, fake.currentTempo, 0.001f)
        waitForText("142 BPM")
        move(LEFT, 2)
        assertEquals(140f, fake.currentTempo, 0.001f)
        tap(DOWN)                   // back to grid
        tap(DOWN)                   // row 1 for the next checks

        shot("beat")

        // --- change the sound on a row through the kit screen ---
        tap(ControllerMapper.KEY_BUTTON_X)
        waitForText("SOUND BROWSER")
        val previewsBefore = fake.triggeredSounds.size
        tap(DOWN)
        assertTrue("kit cursor previews sounds", fake.triggeredSounds.size > previewsBefore)
        tap(A)
        waitForText("SNARE → CLAP")
        assertTrue(fake.rowSounds[1] >= 0)

        // --- row menu: clear row ---
        tap(ControllerMapper.KEY_BUTTON_Y)
        waitForText("CLAP ROW")
        tap(DOWN)
        tap(A)
        assertFalse(fake.hasHit(1, 12))
        assertFalse(fake.hasHit(1, 4))

        // --- save through the name editor, controller only ---
        tap(ControllerMapper.KEY_BUTTON_SELECT)
        waitForText("Save as…")
        tap(A) // Save (no name yet -> name editor)
        waitForText("PROJECT NAME")
        tap(ControllerMapper.KEY_BUTTON_START)
        waitForText("Saved \"Beat 01\"")
        val app = rule.activity.application
        val projectsDir = File(app.filesDir, "projects")
        val projectFiles = projectsDir.listFiles()?.filter { it.name.endsWith(".json") } ?: emptyList()
        assertTrue("project json written", projectFiles.isNotEmpty())

        // --- export WAV ---
        tap(ControllerMapper.KEY_BUTTON_SELECT)
        waitForText("Export WAV")
        move(DOWN, 3)
        tap(A)
        waitForText("Exported WAV")
        assertEquals(1, fake.offlineCalls)
        val exports = File(app.filesDir, "exports").listFiles()?.filter { it.name.endsWith(".wav") } ?: emptyList()
        assertTrue("wav export written: $exports", exports.isNotEmpty())
        assertTrue(exports.first().length() > 40_000)
        shot("export")
        tap(A) // close result
    }
}
