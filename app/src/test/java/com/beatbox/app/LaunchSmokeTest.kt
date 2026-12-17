package com.beatbox.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.beatbox.app.audio.AudioEngine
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w852dp-h393dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LaunchSmokeTest {
    @After
    fun tearDown() {
        BeatboxViewModel.engineFactory = { AudioEngine() }
    }

    private val rule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(CleanAppDataRule()).around(rule)

    @Test
    fun activityLaunchesWithoutNativeEngineAndShowsShell() {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("BEATBOX").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("BEATBOX").assertIsDisplayed()
        rule.onNodeWithText("TEMPO").assertIsDisplayed()
        rule.onNodeWithText("SWING").assertIsDisplayed()
        // Without the native library the app surfaces a real audio error and stays usable.
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("Retry audio").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(rule.onAllNodesWithText("AUDIO ERROR").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("BEATBOX").fetchSemanticsNodes().isNotEmpty())
    }
}
