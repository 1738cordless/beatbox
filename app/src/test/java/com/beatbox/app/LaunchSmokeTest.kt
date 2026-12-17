package com.beatbox.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.beatbox.app.audio.AudioEngine
import com.beatbox.app.ui.BeatboxViewModel
import org.junit.After
import org.junit.Rule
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

    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    @Test
    fun activityLaunchesWithoutNativeEngineAndShowsShell() {
        rule.waitUntil(timeoutMillis = 10_000) {
            rule.onAllNodesWithText("BEATBOX").fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithText("BEATBOX").assertIsDisplayed()
        rule.onNodeWithText("TEMPO").assertIsDisplayed()
        rule.onNodeWithText("SWING").assertIsDisplayed()
        rule.onNodeWithText("KICK").assertIsDisplayed()
        rule.onNodeWithText("808").assertIsDisplayed()
        rule.onNodeWithText("140 BPM").assertIsDisplayed()
    }
}
