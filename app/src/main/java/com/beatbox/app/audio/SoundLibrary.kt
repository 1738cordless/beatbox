package com.beatbox.app.audio

import android.content.Context
import com.beatbox.app.storage.DataStore
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

data class SoundInfo(
    val id: String,
    val name: String,
    val chokeGroup: Int,
    val gain: Float,
    val builtin: Boolean,
    val assetPath: String? = null,
    /** Full path inside the active [DataStore] for non-builtin sounds. */
    val fileName: String? = null,
    /** Kit this sound belongs to ("beatbox" = built-in kit, "user" = loose imports). */
    val kitId: String = "beatbox",
    val kitName: String = "Beatbox",
)

/** A named collection of sounds. Every sound in the library belongs to one kit. */
data class KitInfo(
    val id: String,
    val name: String,
    val builtin: Boolean,
    val soundIds: List<String>,
)

data class KitImportResult(
    val kit: KitInfo?,
    val added: Int,
    val skipped: Int,
    val error: String?,
)

/**
 * Sounds and kits available to the tracks:
 * - the bundled "Beatbox" kit (assets),
 * - "Imported WAVs": single WAV files added with the picker,
 * - drum-kit ZIP archives installed as their own named kits under `kits/<kitId>/`.
 *
 * Originals are stored once in the active [DataStore] and never modified.
 */
class SoundLibrary(private val context: Context, private val store: DataStore) {
    private val list = ArrayList<SoundInfo>()
    private val kits = ArrayList<KitInfo>()
    private val cache = HashMap<String, DecodedAudio>()

    val sounds: List<SoundInfo>
        get() = list

    /** Kits in display order: Beatbox, Imported WAVs (when present), installed ZIP kits. */
    val kitList: List<KitInfo>
        get() = kits.toList()

    fun soundsOf(kitId: String): List<SoundInfo> {
        val kit = kits.firstOrNull { it.id == kitId } ?: return emptyList()
        val ids = kit.soundIds.toHashSet()
        return list.filter { it.id in ids }
    }

    fun load() {
        list.clear()
        kits.clear()
        cache.clear()

        // 1) Bundled kit.
        val builtinIds = ArrayList<String>()
        try {
            val text = context.assets.open("kit/kit.json").bufferedReader().use { it.readText() }
            val arr = JSONObject(text).getJSONArray("sounds")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.getString("id")
                list.add(
                    SoundInfo(
                        id = id,
                        name = o.getString("name"),
                        chokeGroup = o.optInt("chokeGroup", 0),
                        gain = o.optDouble("gain", 1.0).toFloat(),
                        builtin = true,
                        assetPath = "kit/" + o.getString("file"),
                        kitId = "beatbox",
                        kitName = "Beatbox",
                    )
                )
                builtinIds.add(id)
            }
        } catch (_: Exception) {
            // The bundled kit is always packaged; surface an empty library instead of crashing.
        }
        kits.add(KitInfo("beatbox", "Beatbox", true, builtinIds))

        // 2) Loose imported WAVs.
        val importedIds = ArrayList<String>()
        val indexBytes = store.readBytes(LEGACY_INDEX_PATH)
        if (indexBytes != null) {
            try {
                val arr = JSONObject(String(indexBytes, Charsets.UTF_8)).optJSONArray("sounds") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val file = o.optString("file")
                    val path = "sounds/$file"
                    if (file.isNotEmpty() && store.exists(path)) {
                        val id = o.getString("id")
                        list.add(
                            SoundInfo(
                                id = id,
                                name = o.getString("name"),
                                chokeGroup = 0,
                                gain = 1f,
                                builtin = false,
                                fileName = path,
                                kitId = "user",
                                kitName = "Imported WAVs",
                            )
                        )
                        importedIds.add(id)
                    }
                }
            } catch (_: Exception) {
                // A damaged user index must not take the built-in kit down with it.
            }
        }
        if (importedIds.isNotEmpty()) {
            kits.add(KitInfo("user", "Imported WAVs", false, importedIds))
        }

        // 3) Installed drum-kit ZIP kits, sorted by name.
        val zipKits = ArrayList<KitInfo>()
        val kitIndex = readKitIndex()
        for (i in 0 until kitIndex.length()) {
            val ko = kitIndex.optJSONObject(i) ?: continue
            val kitId = ko.optString("id")
            val kitName = ko.optString("name").ifBlank { "Drum kit" }
            val ids = ArrayList<String>()
            val arr = ko.optJSONArray("sounds") ?: continue
            for (j in 0 until arr.length()) {
                val so = arr.getJSONObject(j)
                val file = so.optString("file")
                val path = "kits/$kitId/$file"
                if (file.isEmpty() || !store.exists(path)) continue
                val id = so.optString("id").ifBlank { "k:$kitId:$j" }
                list.add(
                    SoundInfo(
                        id = id,
                        name = so.optString("name").ifBlank { "Sound ${j + 1}" },
                        chokeGroup = 0,
                        gain = so.optDouble("gain", 1.0).toFloat(),
                        builtin = false,
                        fileName = path,
                        kitId = kitId,
                        kitName = kitName,
                    )
                )
                ids.add(id)
            }
            if (ids.isNotEmpty()) zipKits.add(KitInfo(kitId, kitName, false, ids))
        }
        zipKits.sortBy { it.name.lowercase(Locale.US) }
        kits.addAll(zipKits)
    }

    fun find(id: String): SoundInfo? = list.firstOrNull { it.id == id }

    fun kitOf(kitId: String): KitInfo? = kits.firstOrNull { it.id == kitId }

    fun decoded(info: SoundInfo): DecodedAudio? {
        cache[info.id]?.let { return it }
        val bytes = try {
            when {
                info.builtin && info.assetPath != null -> context.assets.open(info.assetPath).use { it.readBytes() }
                info.fileName != null -> store.readBytes(info.fileName)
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

    fun decodedList(): List<Pair<SoundInfo, DecodedAudio>> = list.mapNotNull { s -> decoded(s)?.let { s to it } }

    /**
     * Validates and stores a single user WAV in the "Imported WAVs" kit. Throws
     * [WavDecodeException] when the file cannot be used.
     */
    fun importWav(displayName: String, bytes: ByteArray): SoundInfo {
        val decoded = WavDecoder.decode(bytes)
        val key = UUID.randomUUID().toString().replace("-", "")
        val path = "sounds/$key.wav"
        if (!store.writeBytes(path, bytes)) {
            throw WavDecodeException("Could not save the imported sound")
        }
        val clean = displayName.trim()
            .removeSuffix(".wav").removeSuffix(".WAV").removeSuffix(".Wav")
            .ifBlank { "Imported sound" }
            .take(28)
        val info = SoundInfo(
            id = "user:$key",
            name = clean,
            chokeGroup = 0,
            gain = 1f,
            builtin = false,
            fileName = path,
            kitId = "user",
            kitName = "Imported WAVs",
        )
        list.add(info)
        val existing = kits.firstOrNull { it.id == "user" }
        if (existing != null) {
            kits[kits.indexOf(existing)] = existing.copy(soundIds = existing.soundIds + info.id)
        } else {
            // Keep Beatbox first, Imported WAVs second, ZIP kits after.
            val pos = if (kits.isNotEmpty() && kits[0].id == "beatbox") 1 else 0
            kits.add(pos, KitInfo("user", "Imported WAVs", false, listOf(info.id)))
        }
        cache[info.id] = decoded
        writeLegacyIndex()
        return info
    }

    /**
     * Installs (or replaces) a drum-kit ZIP as its own named kit. The archive is
     * parsed and validated first; nothing is written unless at least one valid
     * WAV was found. Re-importing the same file name replaces the kit in place.
     */
    fun installKitZip(zipFileName: String, zipBytes: ByteArray): KitImportResult {
        val parsed = KitZip.parse(zipFileName, zipBytes)
        if (parsed.error != null) {
            return KitImportResult(null, 0, parsed.skipped, parsed.error)
        }
        val kitId = parsed.kitId
        val old = kits.firstOrNull { it.id == kitId }
        if (old != null) {
            // Remove previous files so a smaller replacement leaves nothing stale.
            list.filter { it.kitId == kitId }.forEach { s -> s.fileName?.let { store.delete(it) } }
            list.removeAll { it.kitId == kitId }
            kits.remove(old)
        }
        val newSounds = ArrayList<SoundInfo>()
        val ids = ArrayList<String>()
        for ((i, zs) in parsed.sounds.withIndex()) {
            val file = "$i.wav"
            val path = "kits/$kitId/$file"
            if (!store.writeBytes(path, zs.bytes)) {
                // Roll back this kit; previous version (if any) is reloaded from disk.
                newSounds.forEach { it.fileName?.let { p -> store.delete(p) } }
                load()
                return KitImportResult(null, 0, parsed.skipped, "Could not save the kit in ${store.kindLabel}")
            }
            val info = SoundInfo(
                id = "k:$kitId:$i",
                name = zs.name,
                chokeGroup = 0,
                gain = 1f,
                builtin = false,
                fileName = path,
                kitId = kitId,
                kitName = parsed.kitName,
            )
            newSounds.add(info)
            ids.add(info.id)
        }
        list.addAll(newSounds)
        val kit = KitInfo(kitId, parsed.kitName, false, ids)
        kits.add(kit)
        sortKits()
        writeKitIndex()
        return KitImportResult(kit, newSounds.size, parsed.skipped, null)
    }

    /** Deletes an installed ZIP kit. Built-in and loose-import kits cannot be deleted. */
    fun deleteKit(kitId: String): Boolean {
        if (kitId == "beatbox" || kitId == "user") return false
        val kit = kits.firstOrNull { it.id == kitId } ?: return false
        list.filter { it.kitId == kitId }.forEach { s ->
            s.fileName?.let { store.delete(it) }
            cache.remove(s.id)
        }
        list.removeAll { it.kitId == kitId }
        kits.remove(kit)
        writeKitIndex()
        return true
    }

    private fun sortKits() {
        val head = kits.filter { it.id == "beatbox" || it.id == "user" }
        val rest = kits.filter { it.id != "beatbox" && it.id != "user" }.sortedBy { it.name.lowercase(Locale.US) }
        kits.clear()
        kits.addAll(head + rest)
    }

    private fun readKitIndex(): JSONArray {
        val bytes = store.readBytes(KIT_INDEX_PATH) ?: return JSONArray()
        return try {
            JSONObject(String(bytes, Charsets.UTF_8)).optJSONArray("kits") ?: JSONArray()
        } catch (_: Exception) {
            JSONArray()
        }
    }

    private fun writeKitIndex() {
        val arr = JSONArray()
        for (kit in kits) {
            if (kit.builtin || kit.id == "user") continue
            val sounds = JSONArray()
            for (s in list.filter { it.kitId == kit.id }) {
                val file = s.fileName?.substringAfterLast('/') ?: continue
                sounds.put(JSONObject().put("id", s.id).put("name", s.name).put("file", file).put("gain", s.gain.toDouble()))
            }
            arr.put(JSONObject().put("id", kit.id).put("name", kit.name).put("sounds", sounds))
        }
        val root = JSONObject().put("format", "beatbox.kits").put("version", 1).put("kits", arr)
        store.writeBytes(KIT_INDEX_PATH, root.toString().toByteArray(Charsets.UTF_8))
    }

    private fun writeLegacyIndex() {
        val arr = JSONArray()
        for (s in list) {
            if (s.kitId == "user") {
                arr.put(JSONObject().put("id", s.id).put("name", s.name).put("file", s.fileName?.removePrefix("sounds/") ?: ""))
            }
        }
        val root = JSONObject().put("format", "beatbox.sounds").put("version", 1).put("sounds", arr)
        store.writeBytes(LEGACY_INDEX_PATH, root.toString().toByteArray(Charsets.UTF_8))
    }

    companion object {
        private const val LEGACY_INDEX_PATH = "sounds/index.json"
        private const val KIT_INDEX_PATH = "kits.json"
        const val BUILTIN_KIT_ID = "beatbox"
        const val USER_KIT_ID = "user"
    }
}
