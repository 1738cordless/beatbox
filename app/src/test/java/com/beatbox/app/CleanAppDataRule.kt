package com.beatbox.app

import org.junit.rules.ExternalResource
import org.robolectric.RuntimeEnvironment
import java.io.File

/**
 * Clears app data before the Activity is launched so every UI test starts from
 * a fresh install (no autosave, projects, presets or storage choice leaking
 * between tests in the same Robolectric JVM).
 */
class CleanAppDataRule : ExternalResource() {
    override fun before() {
        val app = RuntimeEnvironment.getApplication()
        app.filesDir?.listFiles()?.forEach { it.deleteRecursively() }
        File(app.dataDir, "shared_prefs").deleteRecursively()
        File(app.dataDir, "cache").deleteRecursively()
    }
}
