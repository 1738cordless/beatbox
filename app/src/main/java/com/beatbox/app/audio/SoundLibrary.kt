package com.beatbox.app.audio

import android.content.Context
import com.beatbox.app.storage.DataStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class SoundInfo(
    val id: String,
    val name: String,
    val chokeGroup: Int,
    val gain: Float,
    val builtin: Boolean,
    val assetPath: String? = null,
    val fileName: String? = null,
)

/**
 * Sounds available to the rows: the bundled core kit (assets) plus WAV files
 * the user has imported into the active [DataStore]. Imported originals are
 * copied as-is and never modified afterwards.
 */
class SoundLibrary(private val context: Context, private val store: DataStore) {
    private val list = ArrayList<SoundInfo>()
    private val cache = HashMap<String, DecodedAudio>()

    val sounds: List<SoundInfo>
        get() = list

    fun load() {
        list.clear()
        cache.clear()

        try {
            val text = context.assets.open("kit/kit.json").bufferedReader().use { it.readText() }
            val arr = JSONObject(text).getJSONArray("sounds")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    SoundInfo(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        chokeGroup = o.optInt("chokeGroup", 0),
                        gain = o.optDouble("gain", 1.0).toFloat(),
                        builtin = true,
                        assetPath = "kit/" + o.getString("file"),
                    )
                )
            }
        } catch (_: Exception) {
            // The bundled kit is always packaged; if it cannot be read the app
            // surfaces an empty library rather than crashing.
        }

        val indexBytes = store.readBytes(INDEX_PATH)
        if (indexBytes != null) {
            try {
                val arr = JSONObject(String(indexBytes, Charsets.UTF_8)).optJSONArray("sounds") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val fileName = o.optString("file")
                    if (fileName.isNotEmpty() && store.exists("sounds/$fileName")) {
                        list.add(
                            SoundInfo(
                                id = o.getString("id"),
                                name = o.getString("name"),
                                chokeGroup = 0,
                                gain = 1f,
                                builtin = false,
                                fileName = fileName,
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                // A damaged user index must not take the built-in kit down with it.
            }
        }
    }

    fun find(id: String): SoundInfo? = list.firstOrNull { it.id == id }

    fun decoded(info: SoundInfo): DecodedAudio? {
        cache[info.id]?.let { return it }
        val bytes = try {
            when {
                info.builtin && info.assetPath != null -> context.assets.open(info.assetPath).use { it.readBytes() }
                info.fileName != null -> store.readBytes("sounds/${info.fileName}")
                else -> null
            }
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            WavDecoder.decode(bytes).also { cache[info.id] = it }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Validates and stores a user WAV in the active data store. The original
     * bytes are kept as-is. Throws [WavDecodeException] when the file cannot be used.
     */
    fun importWav(displayName: String, bytes: ByteArray): SoundInfo {
        val decoded = WavDecoder.decode(bytes)
        val key = UUID.randomUUID().toString().replace("-", "")
        val fileName = "$key.wav"
        if (!store.writeBytes("sounds/$fileName", bytes)) {
            throw WavDecodeException("Could not save the imported sound")
        }
        val clean = displayName.trim()
            .removeSuffix(".wav").removeSuffix(".WAV").removeSuffix(".Wav")
            .ifBlank { "Imported sound" }
            .take(28)
        val info = SoundInfo(id = "user:$key", name = clean, chokeGroup = 0, gain = 1f, builtin = false, fileName = fileName)
        list.add(info)
        cache[info.id] = decoded
        writeIndex()
        return info
    }

    private fun writeIndex() {
        val arr = JSONArray()
        for (s in list) {
            if (!s.builtin) {
                arr.put(JSONObject().put("id", s.id).put("name", s.name).put("file", s.fileName))
            }
        }
        val root = JSONObject().put("format", "beatbox.sounds").put("version", 1).put("sounds", arr)
        store.writeBytes(INDEX_PATH, root.toString().toByteArray(Charsets.UTF_8))
    }

    companion object {
        private const val INDEX_PATH = "sounds/index.json"
    }
}
