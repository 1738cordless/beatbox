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
import com.beatbox.app.ui.Palette
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
class ThemeDrawerUiTest {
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
        waitFor("engine ready") {
            rule.onAllNodesWithText("Toggle hit").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun drawerNavigationThemesAndKitScreen() {
        // First-run Quick start card, captured for the README before dismissing it with A.
        waitForText("STOPPED")
        waitFor("quick start card") { rule.onAllNodesWithText("Quick start").fetchSemanticsNodes().isNotEmpty() }
        shot("quickstart")
        waitReady()

        val A = ControllerMapper.KEY_BUTTON_A
        val B = ControllerMapper.KEY_BUTTON_B
        val X = ControllerMapper.KEY_BUTTON_X
        val DOWN = ControllerMapper.KEY_DPAD_DOWN
        val SELECT = ControllerMapper.KEY_BUTTON_SELECT
        val R1 = ControllerMapper.KEY_BUTTON_R1

        // Default finish is Black Chrome.
        waitFor("black chrome applied") { !Palette.isLight }

        // SELECT opens the tab drawer.
        tap(SELECT)
        waitForText("TABS")
        waitForText("PROJECT & LIBRARY")
        shot("drawer")

        // Pick "Kit & sounds" (7th item = index 6) from the drawer.
        move(DOWN, 6)
        tap(A)
        waitForText("KIT & SOUNDS")
        waitForText("SHARED BY EVERY PROJECT", substring = true)
        waitForText("SOUND LIBRARY")
        waitForText("BUILT-IN KIT", substring = true)
        assertFalse("kit screen must not flip the theme", Palette.isLight)
        shot("kit")

        // Toggle finish from the drawer: Black Chrome -> White Chrome, live.
        tap(SELECT)
        waitForText("TABS")
        tap(X)
        waitForText("Theme: White")
        waitFor("white chrome applied") { Palette.isLight }
        shot("drawer-white")
        tap(B)
        waitForText("KIT & SOUNDS")
        shot("kit-white")

        // Back to Beat (B is "back to Beat", never the menu) and capture white finish screens.
        tap(B)
        waitForText("Toggle hit")
        shot("beat-white")
        tap(R1)
        waitForText("ROW 1 OF 8")
        waitForText("KEY & TONE", substring = true)
        waitForText("0 st C")
        shot("sound-white")

        // Persisted choice: still white after another drawer open.
        tap(SELECT)
        waitForText("Theme: White")
    }
}
