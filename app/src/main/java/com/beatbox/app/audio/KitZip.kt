package com.beatbox.app.audio

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/** One WAV extracted from a drum-kit ZIP archive. */
data class KitZipSound(val name: String, val bytes: ByteArray)

data class KitZipParse(
    val kitName: String,
    val kitId: String,
    val sounds: List<KitZipSound>,
    val skipped: Int,
    val error: String?,
)

/**
 * Pure parser for drum-kit ZIP archives. Reads entries in memory with strict
 * limits (entry count, per-file size, total size), ignores directories, hidden
 * files and __MACOSX metadata, rejects path traversal outright, and validates
 * every WAV with [WavDecoder] before anything is stored.
 *
 * A kit's identity is derived from the ZIP file name, so dropping an updated
 * copy of the same ZIP into the kits folder replaces the kit in place and keeps
 * the sound ids (and therefore project assignments) stable.
 */
object KitZip {
    const val MAX_SOUNDS = 64
    const val MAX_ENTRY_BYTES = 12 * 1024 * 1024
    const val MAX_TOTAL_BYTES = 80 * 1024 * 1024
    const val MAX_ZIP_BYTES = 48 * 1024 * 1024
    private const val MAX_ENTRIES = 400

    fun baseName(zipFileName: String): String {
        val noPath = zipFileName.substringAfterLast('/').substringAfterLast('\\')
        return noPath.replace(Regex("(?i)\\.zip$"), "").trim()
    }

    /** Display name for a kit: "Trap Kit 2024.zip" -> "Trap Kit 2024". */
    fun displayName(zipFileName: String): String {
        val cleaned = cleanName(baseName(zipFileName))
        return (if (cleaned.isBlank()) "Drum kit" else cleaned).take(22)
    }

    /** Stable kit id from the archive's base name. */
    fun kitIdFor(zipFileName: String): String {
        val base = baseName(zipFileName).lowercase(Locale.US)
        val digest = MessageDigest.getInstance("SHA-1").digest(base.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "z" + hex.take(8)
    }

    fun parse(zipFileName: String, zipBytes: ByteArray): KitZipParse {
        val kitName = displayName(zipFileName)
        val kitId = kitIdFor(zipFileName)
        if (zipBytes.size > MAX_ZIP_BYTES) {
            return KitZipParse(kitName, kitId, emptyList(), 0, "ZIP is larger than 48 MB")
        }
        val sounds = ArrayList<KitZipSound>()
        val usedNames = HashSet<String>()
        var skipped = 0
        var total = 0L
        var entries = 0
        var hitLimit = false
        try {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zin ->
                while (true) {
                    val entry = zin.nextEntry ?: break
                    entries++
                    if (entries > MAX_ENTRIES) {
                        hitLimit = true
                        break
                    }
                    if (entry.isDirectory) continue
                    val raw = entry.name.replace('\\', '/')
                    // Security: never accept absolute or parent-traversing paths.
                    val parts = raw.split('/')
                    if (raw.startsWith("/") || parts.any { it == ".." }) {
                        skipped++
                        continue
                    }
                    val leaf = parts.last()
                    if (leaf.isEmpty() || leaf.startsWith(".") || parts.any { it.equals("__MACOSX", true) || it.startsWith("._") }) {
                        continue
                    }
                    if (!leaf.lowercase(Locale.US).endsWith(".wav")) continue
                    if (sounds.size >= MAX_SOUNDS) {
                        skipped++
                        continue
                    }
                    val bytes = readCapped(zin, MAX_ENTRY_BYTES)
                    if (bytes == null) {
                        skipped++
                        continue
                    }
                    if (total + bytes.size > MAX_TOTAL_BYTES) {
                        skipped++
                        continue
                    }
                    try {
                        WavDecoder.decode(bytes)
                    } catch (_: WavDecodeException) {
                        skipped++
                        continue
                    }
                    total += bytes.size
                    var name = cleanName(leaf.removeSuffix(".wav").removeSuffix(".WAV").removeSuffix(".Wav"))
                        .ifBlank { "Sound ${sounds.size + 1}" }
                        .take(24)
                    var unique = name
                    var n = 2
                    while (!usedNames.add(unique.lowercase(Locale.US))) {
                        unique = "$name $n"
                        n++
                    }
                    name = unique
                    sounds.add(KitZipSound(name, bytes))
                }
            }
        } catch (_: Exception) {
            return KitZipParse(kitName, kitId, emptyList(), skipped, "This file is not a readable ZIP archive")
        }
        if (sounds.isEmpty()) {
            val msg = when {
                hitLimit -> "The archive has too many entries to be a drum kit"
                skipped > 0 -> "None of the WAV files in this ZIP could be read"
                else -> "No WAV files were found inside the ZIP"
            }
            return KitZipParse(kitName, kitId, emptyList(), skipped, msg)
        }
        return KitZipParse(kitName, kitId, sounds, skipped, null)
    }

    private fun readCapped(input: ZipInputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(32 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun cleanName(raw: String): String {
        val s = raw.replace('_', ' ').replace('-', ' ').replace(Regex("\\s+"), " ").trim()
        return s.replace(Regex("""[\\/:*?"<>|]"""), "").trim()
    }
}
