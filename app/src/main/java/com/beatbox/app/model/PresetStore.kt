package com.beatbox.app.model

import android.util.Base64
import com.beatbox.app.storage.DataStore
import org.json.JSONObject

data class Preset(val name: String, val params: SoundParams)

class PresetFormatException(message: String) : Exception(message)

object PresetCodec {
    const val FORMAT_NAME = "beatbox.preset"
    const val FORMAT_VERSION = 1

    fun toJson(preset: Preset): String {
        val p = preset.params
        return JSONObject()
            .put("format", FORMAT_NAME)
            .put("version", FORMAT_VERSION)
            .put("name", preset.name)
            .put("params", JSONObject()
                .put("semitone", p.semitone)
                .put("trimMs", p.trimMs)
                .put("attackMs", p.attackMs)
                .put("releaseMs", p.releaseMs)
                .put("cutoffHz", p.cutoffHz)
                .put("drive", Math.round(p.drive * 100f) / 100.0)
                .put("reverse", p.reverse))
            .toString(2)
    }

    fun fromJson(text: String): Preset {
        val root = try {
            JSONObject(text)
        } catch (_: Exception) {
            throw PresetFormatException("Not a valid preset file")
        }
        if (root.optString("format") != FORMAT_NAME) throw PresetFormatException("Unrecognised preset format")
        val version = root.optInt("version", -1)
        if (version != FORMAT_VERSION) throw PresetFormatException("Unsupported preset version ($version)")
        val o = root.optJSONObject("params") ?: throw PresetFormatException("Preset has no parameters")
        val rawCutoff = o.optInt("cutoffHz", 0)
        val cutoff = if (rawCutoff <= 0) 0 else rawCutoff.coerceIn(SoundParams.MIN_CUTOFF_HZ, SoundParams.MAX_CUTOFF_HZ)
        val drive = o.optDouble("drive", 0.0).toFloat().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
        val name = root.optString("name").ifBlank { "Preset" }.take(MAX_NAME_LENGTH)
        return Preset(
            name,
            SoundParams(
                semitone = o.optInt("semitone", 0).coerceIn(SoundParams.MIN_SEMITONE, SoundParams.MAX_SEMITONE),
                trimMs = o.optInt("trimMs", 0).coerceIn(0, SoundParams.MAX_TRIM_MS),
                attackMs = o.optInt("attackMs", 0).coerceIn(0, SoundParams.MAX_ATTACK_MS),
                releaseMs = o.optInt("releaseMs", 0).coerceIn(0, SoundParams.MAX_RELEASE_MS),
                cutoffHz = cutoff,
                drive = drive,
                reverse = o.optBoolean("reverse", false),
            ),
        )
    }
}

/** Sound presets stored as small JSON files in the active data store. */
class PresetStore(private val store: DataStore) {
    private fun pathFor(name: String): String {
        val key = Base64.encodeToString(
            name.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        return "presets/$key.json"
    }

    fun exists(name: String): Boolean = store.exists(pathFor(name))

    fun names(): List<String> = list().map { it.name }

    fun list(): List<Preset> {
        val out = ArrayList<Preset>()
        for (e in store.list("presets")) {
            if (!e.name.endsWith(".json")) continue
            val bytes = store.readBytes("presets/${e.name}") ?: continue
            try {
                out.add(PresetCodec.fromJson(String(bytes, Charsets.UTF_8)))
            } catch (_: Exception) {
            }
        }
        out.sortBy { it.name.lowercase() }
        return out
    }

    fun load(name: String): Preset? {
        val bytes = store.readBytes(pathFor(name)) ?: return null
        return try {
            PresetCodec.fromJson(String(bytes, Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    fun save(name: String, params: SoundParams): Boolean {
        val clean = name.trim().take(MAX_NAME_LENGTH)
        if (clean.isEmpty()) return false
        return store.writeBytes(pathFor(clean), PresetCodec.toJson(Preset(clean, params)).toByteArray(Charsets.UTF_8))
    }

    fun delete(name: String): Boolean = store.delete(pathFor(name))
}
