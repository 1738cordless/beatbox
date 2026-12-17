package com.beatbox.app.model

import android.util.Base64
import com.beatbox.app.storage.DataStore

data class ProjectSummary(val name: String, val bpm: Float, val modifiedAt: Long)

/**
 * Projects live as versioned JSON files inside the active [DataStore].
 * Saves keep the previous good copy as .bak and fall back to it automatically
 * when the main file cannot be parsed.
 */
class ProjectStore(private val store: DataStore) {
    private fun keyFor(name: String): String = Base64.encodeToString(
        name.toByteArray(Charsets.UTF_8),
        Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
    )

    private fun pathFor(name: String) = "projects/${keyFor(name)}.json"
    private fun bakFor(name: String) = pathFor(name) + ".bak"
    private val autosavePath = "projects/autosave.json"
    private val autosaveBakPath = "projects/autosave.json.bak"

    fun exists(name: String): Boolean = store.exists(pathFor(name))

    @Synchronized
    fun save(name: String, json: String): Boolean {
        val target = pathFor(name)
        val bak = bakFor(name)
        try {
            if (store.exists(target)) {
                store.readBytes(target)?.let { store.writeBytes(bak, it) }
            }
            return store.writeBytes(target, json.toByteArray(Charsets.UTF_8))
        } catch (_: Exception) {
            return false
        }
    }

    fun load(name: String): ProjectData {
        var firstError: Exception? = null
        val main = store.readBytes(pathFor(name))
        if (main != null) {
            try {
                return ProjectCodec.fromJson(String(main, Charsets.UTF_8))
            } catch (e: Exception) {
                firstError = e
            }
        }
        val bak = store.readBytes(bakFor(name))
        if (bak != null) {
            try {
                val recovered = ProjectCodec.fromJson(String(bak, Charsets.UTF_8))
                store.writeBytes(pathFor(name), bak)
                return recovered
            } catch (_: Exception) {
            }
        }
        throw firstError ?: ProjectFormatException("Project not found")
    }

    fun delete(name: String): Boolean {
        val a = store.delete(pathFor(name))
        store.delete(bakFor(name))
        return a
    }

    fun list(): List<ProjectSummary> {
        val out = ArrayList<ProjectSummary>()
        for (e in store.list("projects")) {
            if (!e.name.endsWith(".json") || e.name.startsWith("autosave")) continue
            val bytes = store.readBytes("projects/${e.name}") ?: continue
            try {
                val p = ProjectCodec.fromJson(String(bytes, Charsets.UTF_8))
                val name = p.name ?: continue
                out.add(ProjectSummary(name, p.bpm, e.modifiedAt))
            } catch (_: Exception) {
                // Unreadable project: left alone, recovery happens on explicit load.
            }
        }
        out.sortByDescending { it.modifiedAt }
        return out
    }

    fun nextSuggestedName(): String {
        for (i in 1..99) {
            val candidate = "Beat " + i.toString().padStart(2, '0')
            if (!exists(candidate)) return candidate
        }
        return "Beat 99"
    }

    @Synchronized
    fun autosave(json: String) {
        try {
            val bytes = json.toByteArray(Charsets.UTF_8)
            if (store.exists(autosavePath)) {
                store.readBytes(autosavePath)?.let { store.writeBytes(autosaveBakPath, it) }
            }
            store.writeBytes(autosavePath, bytes)
        } catch (_: Exception) {
        }
    }

    fun loadAutosave(): ProjectData? {
        for (path in listOf(autosavePath, autosaveBakPath)) {
            val bytes = store.readBytes(path) ?: continue
            try {
                return ProjectCodec.fromJson(String(bytes, Charsets.UTF_8))
            } catch (_: Exception) {
            }
        }
        return null
    }
}
