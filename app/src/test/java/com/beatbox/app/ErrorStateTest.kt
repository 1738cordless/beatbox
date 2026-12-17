package com.beatbox.app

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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.rules.RuleChain
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w852dp-h393dp-land-xhdpi")
class ErrorStateTest {
    private val fake = FakeEngine().also { e ->
        e.failStartWith = -889
        BeatboxViewModel.engineFactory = { e }
    }

    private val rule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(CleanAppDataRule()).around(rule)

    @After
    fun tearDown() {
        BeatboxViewModel.engineFactory = { AudioEngine() }
    }

    private fun waitForText(text: String, timeoutMs: Long = 8000) {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            ShadowLooper.idleMainLooper()
            rule.waitForIdle()
            if (rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()) return
            Thread.sleep(25)
        }
        throw AssertionError("Timed out waiting for: $text\n" + rule.onRoot().printToString(maxDepth = 8))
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

    @Test
    fun streamFailureShowsErrorAndControllerRetryRecovers() {
        // First-run Quick start is readable and dismissible even while audio is in error.
        waitForText("Quick start")
        tap(ControllerMapper.KEY_BUTTON_A)
        waitForText("AUDIO ERROR")
        waitForText("Retry audio")
        // Pressing A retries and recovers once the device is available again.
        fake.failStartWith = 0
        tap(ControllerMapper.KEY_BUTTON_A)
        waitForText("STOPPED")
        waitForText("Toggle hit")
        assertEquals(1, fake.startCount)
        // The kick is playable right away.
        tap(ControllerMapper.KEY_BUTTON_A)
        assertTrue(fake.hasHit(0, 0))
    }
}
