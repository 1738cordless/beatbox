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
class OverlayUiTest {
    private val fake = FakeEngine().also { e -> BeatboxViewModel.engineFactory = { e } }

    private val rule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(CleanAppDataRule()).around(rule)

    @After
    fun tearDown() {
        BeatboxViewModel.engineFactory = { AudioEngine() }
    }

    private fun tap(code: Int) {
        val t = SystemClock.uptimeMillis()
        rule.runOnUiThread {
            rule.activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
            rule.activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
        }
        ShadowLooper.idleMainLooper()
        rule.waitForIdle()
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

    private fun shot(name: String) {
        ShadowLooper.idleMainLooper()
        rule.waitForIdle()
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
        val end = System.currentTimeMillis() + 8000
        while (System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper()
            rule.waitForIdle()
            if (fake.soundLoads >= 10 && rule.onAllNodesWithText("Toggle hit").fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(25)
        }
        throw AssertionError("Engine never became ready")
    }

    private fun back() {
        val t = SystemClock.uptimeMillis()
        rule.runOnUiThread {
            rule.activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0))
            rule.activity.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0))
        }
        ShadowLooper.idleMainLooper()
        rule.waitForIdle()
    }

    @Test
    fun overlaysNavigateWithDpad() {
        waitForText("STOPPED")
        // First-run Quick start card: dismiss with A.
        waitForText("Quick start")
        tap(ControllerMapper.KEY_BUTTON_A)
        ShadowLooper.idleMainLooper()
        rule.waitForIdle()
        waitReady()
        // SELECT opens the tab drawer listing every screen plus project actions.
        tap(ControllerMapper.KEY_BUTTON_SELECT)
        waitForText("TABS")
        waitForText("Sound editor")
        waitForText("Kit & sounds")
        waitForText("Import sounds…")
        shot("drawer")
        tap(ControllerMapper.KEY_BUTTON_B) // close drawer

        // The handheld Back button opens the project menu (B never does).
        tap(ControllerMapper.KEY_BUTTON_B)
        assertTrue(rule.onAllNodesWithText("Save as…").fetchSemanticsNodes().isEmpty())
        back()
        waitForText("Open project…")
        // Menu now has 11 items: wrap up through Close to Controls & help (index 9).
        tap(ControllerMapper.KEY_DPAD_UP) // wraps to Close (index 10)
        tap(ControllerMapper.KEY_DPAD_UP) // Controls & help (index 9)
        tap(ControllerMapper.KEY_BUTTON_A)
        waitForText("Controls")
        waitForText("BPM & SWING", substring = true)
        shot("help")
        tap(ControllerMapper.KEY_BUTTON_A) // close help

        // Storage overlay reachable and lists internal storage (menu item 6).
        back()
        move(ControllerMapper.KEY_DPAD_DOWN, 6)
        tap(ControllerMapper.KEY_BUTTON_A)
        waitForText("STORAGE LOCATION")
        waitForText("App storage")
        shot("storage")
        tap(ControllerMapper.KEY_BUTTON_B) // back to menu
        waitForText("Save as…")
        tap(ControllerMapper.KEY_BUTTON_B) // close menu
    }
}
