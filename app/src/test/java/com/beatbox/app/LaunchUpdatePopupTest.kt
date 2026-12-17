package com.beatbox.app

import android.app.Application
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import com.beatbox.app.audio.AudioEngine
import com.beatbox.app.input.ControllerMapper
import com.beatbox.app.ui.BeatboxViewModel
import com.beatbox.app.updater.CheckOutcome
import com.beatbox.app.updater.ReleaseAsset
import com.beatbox.app.updater.ReleaseInfo
import com.beatbox.app.updater.Updater
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Launch-time update check must surface a clean controller-driven card on the first screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w852dp-h393dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LaunchUpdatePopupTest {
    private val fakeEngine = FakeEngine().also { e -> BeatboxViewModel.engineFactory = { e } }

    // Set before the Activity rule launches so the very first launch check uses the fake.
    init {
        BeatboxViewModel.updaterFactory = { FakeUpdater(it) }
    }

    private class FakeUpdater(app: Application) : Updater(app) {
        override val currentVersion: String get() = "2.2.0"
        override suspend fun check(): CheckOutcome {
            val asset = ReleaseAsset("Beatbox-2.3.0.apk", "https://example.invalid/beatbox.apk", 4_500_000L)
            val release = ReleaseInfo(
                tag = "v2.3.0",
                version = "2.3.0",
                notes = "• Faster start-up\n• New chrome trim\n• Bug fixes",
                htmlUrl = "https://example.invalid/release",
                assets = listOf(asset),
                publishedAt = "2026-12-17T00:00:00Z",
            )
            return CheckOutcome.Available(release, asset, "2.2.0")
        }
    }

    private val rule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(CleanAppDataRule()).around(rule)

    @After
    fun tearDown() {
        BeatboxViewModel.engineFactory = { AudioEngine() }
        BeatboxViewModel.updaterFactory = { Updater(it) }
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

    @Test
    fun launchCheckShowsUpdateCardAndCanBeDismissed() {
        // First launch: the update card appears by itself with the new version.
        waitForText("SOFTWARE UPDATE")
        waitForText("Beatbox 2.3.0")
        waitForText("INSTALLED 2.2.0", substring = true)
        waitForText("Update now")
        waitForText("Not now")
        waitForText("Faster start-up", substring = true)
        // Capture the launch card for the docs before dismissing it.
        var captured: android.graphics.Bitmap? = null
        rule.runOnUiThread {
            val view = rule.activity.window.decorView
            val w = if (view.width > 0) view.width else 1704
            val h = if (view.height > 0) view.height else 786
            val bmp = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(bmp))
            captured = bmp
        }
        val dir = java.io.File("build/screenshots").apply { mkdirs() }
        java.io.FileOutputStream(java.io.File(dir, "update.png")).use { out ->
            captured!!.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        }

        // B dismisses it ("Not now"); on a fresh install Quick start takes its place.
        tap(ControllerMapper.KEY_BUTTON_B)
        waitForText("Quick start")
        // A closes Quick start and the app is usable straight away.
        tap(ControllerMapper.KEY_BUTTON_A)
        waitForText("Toggle hit")
    }
}
