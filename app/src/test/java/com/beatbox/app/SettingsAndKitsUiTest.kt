package com.beatbox.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.printToString
import androidx.lifecycle.ViewModelProvider
import com.beatbox.app.audio.AudioEngine
import com.beatbox.app.audio.KitFolder
import com.beatbox.app.audio.KitZip
import com.beatbox.app.input.ControllerMapper
import com.beatbox.app.ui.AccentChoice
import com.beatbox.app.ui.BeatboxViewModel
import com.beatbox.app.ui.Palette
import com.beatbox.app.ui.Screen
import org.junit.After
import org.junit.Assert.assertEquals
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * End-to-end UI test for the black & white build: drawer, Settings accent
 * colour, drum-kit ZIP import (picker path via VM), kits folder scan and kit
 * deletion through the controller.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w852dp-h393dp-land-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsAndKitsUiTest {
    private val fake = FakeEngine().also { e -> BeatboxViewModel.engineFactory = { e } }

    private val rule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val chain: RuleChain = RuleChain.outerRule(CleanAppDataRule()).around(rule)

    private val vm: BeatboxViewModel
        get() = ViewModelProvider(rule.activity)[BeatboxViewModel::class.java]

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
        waitFor("engine ready") { rule.onAllNodesWithText("Toggle hit").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun wav(ms: Int = 80, freq: Double = 220.0, rate: Int = 22050): ByteArray {
        val n = rate * ms / 1000
        val data = ByteArray(n * 2)
        for (i in 0 until n) {
            val v = (Math.sin(2.0 * Math.PI * freq * i / rate) * 10000.0).toInt()
            data[i * 2] = (v and 0xFF).toByte()
            data[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        val out = ByteArrayOutputStream()
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()); h.putInt(36 + data.size); h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(1); h.putInt(rate)
        h.putInt(rate * 2); h.putShort(2); h.putShort(16)
        h.put("data".toByteArray()); h.putInt(data.size)
        out.write(h.array()); out.write(data)
        return out.toByteArray()
    }

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z ->
            for ((name, bytes) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return bo.toByteArray()
    }

    private fun waitAccent(choice: AccentChoice) {
        waitFor("accent ${choice.label}") { vm.state.value.accent == choice }
        waitFor("palette ${choice.label}") { Palette.Accent == choice.color }
    }

    @Test
    fun drawerSettingsAccentKitImportFolderScanAndDelete() {
        val A = ControllerMapper.KEY_BUTTON_A
        val B = ControllerMapper.KEY_BUTTON_B
        val Y = ControllerMapper.KEY_BUTTON_Y
        val UP = ControllerMapper.KEY_DPAD_UP
        val DOWN = ControllerMapper.KEY_DPAD_DOWN
        val LEFT = ControllerMapper.KEY_DPAD_LEFT
        val RIGHT = ControllerMapper.KEY_DPAD_RIGHT
        val SELECT = ControllerMapper.KEY_BUTTON_SELECT
        val R1 = ControllerMapper.KEY_BUTTON_R1

        // First-run Quick start card, captured for the README before dismissing it with A.
        waitForText("STOPPED")
        waitFor("quick start card") { rule.onAllNodesWithText("Quick start").fetchSemanticsNodes().isNotEmpty() }
        shot("quickstart")
        waitReady()

        // SELECT opens the tab drawer: eight screens plus actions, no theme row any more.
        tap(SELECT)
        waitForText("TABS")
        waitForText("PROJECT & LIBRARY")
        waitForText("Settings")
        waitForText("Import kit (.zip)…")
        assertTrue("theme row removed", rule.onAllNodesWithText("Theme: White").fetchSemanticsNodes().isEmpty())
        shot("drawer")
        tap(B)
        settle()

        // Drawer -> Settings (8th screen row, index 7).
        tap(SELECT)
        waitForText("TABS")
        move(DOWN, 7)
        tap(A)
        waitForText("SETTINGS")
        waitForText("ACCENT COLOUR")
        waitForText("Kits folder…")
        waitForText("Rescan kits folder")
        waitForText("Import kit (.zip)…")
        shot("settings")

        // Accent colour: RIGHT changes it live, the palette follows, everything else stays black/white.
        assertFalse(Palette.isLight)
        tap(RIGHT)
        waitAccent(AccentChoice.SILVER)
        waitForText("Accent: Silver")
        move(LEFT, 1)
        waitAccent(AccentChoice.WHITE)
        move(LEFT, 4) // WHITE -> LIME -> GREEN -> CYAN -> BLUE
        waitAccent(AccentChoice.BLUE)
        waitForText("Accent: Blue")
        shot("settings-blue")
        move(RIGHT, 4) // BLUE -> CYAN -> GREEN -> LIME -> WHITE
        waitAccent(AccentChoice.WHITE)

        // Import a drum-kit ZIP through the picker path (same entry point MainActivity uses).
        val kitZip = zip(
            listOf(
                "Test Kit/Kick_Tuned.wav" to wav(freq = 120.0),
                "Test Kit/Snare_Hit.wav" to wav(freq = 320.0),
                "Test Kit/readme.txt" to "notes".toByteArray(),
            )
        )
        rule.runOnUiThread { vm.importKitZipFiles(listOf("Test Kit.zip" to kitZip)) }
        waitFor("kit installed") { vm.state.value.kits.any { it.name == "Test Kit" } }
        waitFor("kit screen opened") { vm.state.value.screen == Screen.KIT }
        waitForText("KIT & SOUNDS")
        waitForText("Test Kit")
        waitForText("Kick Tuned")
        waitForText("Snare Hit")
        waitForText("SOUND LIBRARY", substring = true)
        waitForText("SHARED BY EVERY PROJECT", substring = true)
        shot("kit")

        // A assigns the selected kit sound to the selected track and returns to Beat.
        val expectedId = "k:${KitZip.kitIdFor("Test Kit.zip")}:0"
        tap(A)
        waitFor("assigned from kit") { vm.state.value.project.rows[0].soundId == expectedId && vm.state.value.screen == Screen.BEAT }
        waitFor("row sound synced") { fake.rowSounds[0] >= 0 }

        // Kits folder: drop a ZIP into the default drop folder, rescan from Settings.
        val dir = KitFolder.defaultDir(rule.activity)
        assertTrue("default kits folder exists", dir != null)
        val folderZip = File(dir!!, "Folder Kit.zip")
        folderZip.writeBytes(zip(listOf("Folder_Kit/rimshot.wav" to wav(freq = 400.0))))
        try {
            move(R1, 6) // BEAT -> SOUND -> PIANO -> PLAYLIST -> MIXER -> KIT -> SETTINGS
            waitForText("SETTINGS")
            move(DOWN, 2) // accent -> Kits folder -> Rescan kits folder
            tap(A)
            waitFor("folder kit loaded from kits folder") { vm.state.value.kits.any { it.name == "Folder Kit" } }
            waitForText("SETTINGS")
            shot("settings-kits")
        } finally {
            folderZip.delete()
        }

        // Open Kits (drawer index 6): it opens on the kit holding the track's current sound (Test Kit).
        tap(SELECT)
        waitForText("TABS")
        tap(UP) // SETTINGS row -> Kits row
        tap(A)
        waitForText("KIT & SOUNDS")
        waitFor("opens on the track's kit") { vm.state.value.kits.getOrNull(vm.state.value.kitIndex)?.name == "Test Kit" }
        // LEFT switches to the previous kit in the list (sorted by name: Folder Kit before Test Kit).
        tap(LEFT)
        waitFor("folder kit selected") { vm.state.value.kits.getOrNull(vm.state.value.kitIndex)?.name == "Folder Kit" }
        waitForText("rimshot")

        // Y opens the kit menu; delete the installed kit (item 5 = index 4).
        tap(Y)
        waitForText("KIT MENU")
        move(DOWN, 4)
        tap(A)
        waitFor("folder kit deleted") { vm.state.value.kits.none { it.name == "Folder Kit" } }
        assertEquals("Test Kit still installed", 2, vm.state.value.kits.size)
        waitFor("kits screen after delete") { vm.state.value.screen == Screen.KIT }

        // B goes back to Beat.
        tap(B)
        waitForText("Toggle hit")
    }
}
