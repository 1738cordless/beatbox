package com.beatbox.app.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File
import java.io.FileOutputStream

data class StoreEntry(val name: String, val size: Long, val modifiedAt: Long)

/**
 * Where Beatbox keeps its own files (projects, imported sounds, exports).
 * Paths are relative, '/'-separated, e.g. "projects/abc.json".
 */
interface DataStore {
    val kindLabel: String
    val locationLabel: String
    fun exists(path: String): Boolean
    fun readBytes(path: String): ByteArray?
    fun writeBytes(path: String, bytes: ByteArray): Boolean
    fun delete(path: String): Boolean
    fun list(dir: String): List<StoreEntry>
}

/** Plain filesystem store: internal app storage, or an app folder on a removable SD card. */
class FileDataStore(private val root: File, override val kindLabel: String) : DataStore {
    val rootPath: String get() = root.absolutePath
    override val locationLabel: String get() = root.absolutePath

    private fun file(path: String) = File(root, path)

    override fun exists(path: String): Boolean = file(path).isFile

    override fun readBytes(path: String): ByteArray? {
        return try {
            val f = file(path)
            if (f.isFile) f.readBytes() else null
        } catch (_: Exception) {
            null
        }
    }

    override fun writeBytes(path: String, bytes: ByteArray): Boolean {
        return try {
            val f = file(path)
            val parent = f.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) return false
            val tmp = File(parent, f.name + ".tmp")
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
            if (f.exists()) f.delete()
            if (!tmp.renameTo(f)) {
                f.writeBytes(bytes)
                tmp.delete()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun delete(path: String): Boolean {
        return try {
            val f = file(path)
            f.exists() && f.delete()
        } catch (_: Exception) {
            false
        }
    }

    override fun list(dir: String): List<StoreEntry> {
        val d = file(dir)
        val fs = d.listFiles() ?: return emptyList()
        return fs.filter { it.isFile }.map { StoreEntry(it.name, it.length(), it.lastModified()) }
    }
}

/** Storage Access Framework store for a user-picked folder (works on SD cards and USB drives). */
class SafDataStore(private val context: Context, private val treeUri: Uri) : DataStore {
    private val resolver = context.contentResolver
    private val treeDocId: String = DocumentsContract.getTreeDocumentId(treeUri)

    override val kindLabel: String = "Chosen folder"
    override val locationLabel: String
        get() = queryDisplayName(treeUri) ?: "Chosen folder"

    private fun docUri(docId: String) = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            resolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun findChild(parentDocId: String, name: String, wantDir: Boolean): String? {
        return try {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(1) == name) {
                        val isDir = c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR
                        if (isDir == wantDir) return c.getString(0)
                    }
                }
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun ensureDir(parentDocId: String, name: String): String? {
        findChild(parentDocId, name, true)?.let { return it }
        return try {
            val created = DocumentsContract.createDocument(
                resolver, docUri(parentDocId), DocumentsContract.Document.MIME_TYPE_DIR, name,
            ) ?: return null
            DocumentsContract.getDocumentId(created)
        } catch (_: Exception) {
            null
        }
    }

    private fun ensureDirPath(dirPath: String): String? {
        var cur = treeDocId
        for (part in dirPath.split('/')) {
            if (part.isEmpty()) continue
            cur = findChild(cur, part, true) ?: ensureDir(cur, part) ?: return null
        }
        return cur
    }

    /** Returns the document id for an existing file at [path], or null. */
    private fun find(path: String): String? {
        val parts = path.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null
        var cur = treeDocId
        for (i in 0 until parts.size - 1) {
            cur = findChild(cur, parts[i], true) ?: return null
        }
        return findChild(cur, parts.last(), false)
    }

    override fun exists(path: String): Boolean = find(path) != null

    override fun readBytes(path: String): ByteArray? {
        val id = find(path) ?: return null
        return try {
            resolver.openInputStream(docUri(id))?.use { it.readBytes() }
        } catch (_: Exception) {
            null
        }
    }

    override fun writeBytes(path: String, bytes: ByteArray): Boolean {
        return try {
            val parts = path.split('/').filter { it.isNotEmpty() }
            if (parts.isEmpty()) return false
            val parentId = if (parts.size == 1) treeDocId else (ensureDirPath(parts.dropLast(1).joinToString("/")) ?: return false)
            val name = parts.last()
            val id = findChild(parentId, name, false) ?: run {
                val mime = when {
                    name.endsWith(".json") -> "application/json"
                    name.endsWith(".wav") -> "audio/wav"
                    else -> "application/octet-stream"
                }
                val created = DocumentsContract.createDocument(resolver, docUri(parentId), mime, name) ?: return false
                DocumentsContract.getDocumentId(created)
            }
            resolver.openOutputStream(docUri(id), "wt")?.use { it.write(bytes) } ?: return false
            true
        } catch (_: Exception) {
            false
        }
    }

    override fun delete(path: String): Boolean {
        val id = find(path) ?: return false
        return try {
            DocumentsContract.deleteDocument(resolver, docUri(id))
        } catch (_: Exception) {
            false
        }
    }

    override fun list(dir: String): List<StoreEntry> {
        val parentId = if (dir.isEmpty()) treeDocId else (ensureDirPath(dir) ?: return emptyList())
        val out = ArrayList<StoreEntry>()
        try {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(3) == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    out.add(StoreEntry(c.getString(0), c.getLong(1), c.getLong(2)))
                }
            }
        } catch (_: Exception) {
        }
        return out
    }
}

/**
 * Chooses and remembers where app data lives: private internal storage, an
 * app folder on a removable SD card, or a folder the user picked.
 */
class StorageManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("beatbox_prefs", Context.MODE_PRIVATE)

    val sdRoot: File? = detectSdRoot()

    init {
        // Never trust a remembered folder that is no longer accessible (card removed, permission revoked).
        if (prefs.getString(KEY_KIND, KIND_INTERNAL) == KIND_SAF) {
            val uri = prefs.getString(KEY_URI, null)
            val ok = uri != null && context.contentResolver.persistedUriPermissions.any { it.uri.toString() == uri && it.isWritePermission }
            if (!ok) prefs.edit().putString(KEY_KIND, KIND_INTERNAL).remove(KEY_URI).apply()
        }
    }

    val kind: String get() = prefs.getString(KEY_KIND, KIND_INTERNAL) ?: KIND_INTERNAL

    /** Persisted accent colour choice (AccentChoice enum name; empty = white). */
    val accentName: String get() = prefs.getString(KEY_ACCENT, "") ?: ""

    fun saveAccent(name: String) {
        prefs.edit().putString(KEY_ACCENT, name).apply()
    }

    /** User-chosen folder whose ZIP files are loaded as drum kits (SAF tree URI). */
    val kitFolderUri: String? get() = prefs.getString(KEY_KIT_FOLDER, null)

    fun saveKitFolder(uri: String?) {
        val e = prefs.edit()
        if (uri == null) e.remove(KEY_KIT_FOLDER) else e.putString(KEY_KIT_FOLDER, uri)
        e.apply()
    }

    /** Fingerprint of the last kits-folder scan; avoids re-importing unchanged archives. */
    val kitScanKey: String? get() = prefs.getString(KEY_KIT_SCAN, null)

    fun saveKitScanKey(key: String?) {
        val e = prefs.edit()
        if (key == null) e.remove(KEY_KIT_SCAN) else e.putString(KEY_KIT_SCAN, key)
        e.apply()
    }

    /** Whether the first-run Quick start card has been dismissed. */
    val tourSeen: Boolean get() = prefs.getBoolean(KEY_TOUR, false)

    fun markTourSeen() {
        prefs.edit().putBoolean(KEY_TOUR, true).apply()
    }
    val safUri: String? get() = prefs.getString(KEY_URI, null)
    val lastUpdateCheckMs: Long get() = prefs.getLong(KEY_UPDATE_CHECK, 0L)

    fun markUpdateChecked(timeMs: Long) {
        prefs.edit().putLong(KEY_UPDATE_CHECK, timeMs).apply()
    }

    fun internalStore(): DataStore = FileDataStore(context.filesDir, "App storage")

    fun sdStore(): DataStore? = sdRoot?.let { FileDataStore(it, "SD card") }

    fun safStore(uri: Uri): DataStore = SafDataStore(context, uri)

    /** Opens the store for the persisted choice; falls back to internal storage if unavailable. */
    fun open(): DataStore {
        return when (kind) {
            KIND_SD -> sdStore() ?: internalStore()
            KIND_SAF -> {
                val uri = safUri
                val store = if (uri != null) runCatching { safStore(Uri.parse(uri)) }.getOrNull() else null
                store ?: internalStore()
            }
            else -> internalStore()
        }
    }

    fun saveChoice(newKind: String, safUri: Uri? = null) {
        val edit = prefs.edit().putString(KEY_KIND, newKind)
        if (newKind == KIND_SAF && safUri != null) edit.putString(KEY_URI, safUri.toString()) else if (newKind != KIND_SAF) edit.remove(KEY_URI)
        edit.apply()
    }

    /** Copies projects, sounds and exports from one store to another. */
    fun copyData(from: DataStore, to: DataStore): Pair<Int, Boolean> {
        var copied = 0
        var ok = true
        for (dir in DATA_DIRS) {
            for (e in from.list(dir)) {
                if (e.name.endsWith(".tmp")) continue
                val bytes = from.readBytes("$dir/${e.name}")
                if (bytes == null) {
                    ok = false
                    continue
                }
                if (to.writeBytes("$dir/${e.name}", bytes)) copied++ else ok = false
            }
        }
        // Installed ZIP kits: root kit index (kits.json) + nested kits/<kitId>/<file>.
        val kitIndexBytes = from.readBytes("kits.json")
        val nested = kitIndexBytes?.let { bytes ->
            if (to.writeBytes("kits.json", bytes)) copied++ else ok = false
            runCatching { org.json.JSONObject(String(bytes, Charsets.UTF_8)).optJSONArray("kits") }.getOrNull()
        }
        if (nested != null) {
            for (i in 0 until nested.length()) {
                val ko = nested.optJSONObject(i) ?: continue
                val kitId = ko.optString("id")
                val arr = ko.optJSONArray("sounds") ?: continue
                for (j in 0 until arr.length()) {
                    val file = arr.optJSONObject(j)?.optString("file") ?: continue
                    val path = "kits/$kitId/$file"
                    val bytes = from.readBytes(path)
                    if (bytes == null) {
                        ok = false
                        continue
                    }
                    if (to.writeBytes(path, bytes)) copied++ else ok = false
                }
            }
        }
        return copied to ok
    }

    private fun detectSdRoot(): File? {
        val dirs = context.getExternalFilesDirs(null).filterNotNull()
        if (dirs.size < 2) return null
        for (dir in dirs.drop(1)) {
            if (dir.absolutePath == context.filesDir.absolutePath) continue
            val root = File(dir, "Beatbox")
            try {
                if (!root.exists() && !root.mkdirs()) continue
                val probe = File(root, ".probe")
                probe.writeText("ok")
                probe.delete()
                return root
            } catch (_: Exception) {
                continue
            }
        }
        return null
    }

    companion object {
        const val KIND_INTERNAL = "internal"
        const val KIND_SD = "sd"
        const val KIND_SAF = "saf"
        private const val KEY_KIND = "storage_kind"
        private const val KEY_URI = "storage_uri"
        private const val KEY_UPDATE_CHECK = "last_update_check"
        private const val KEY_ACCENT = "accent_name"
        private const val KEY_KIT_FOLDER = "kit_folder_uri"
        private const val KEY_KIT_SCAN = "kit_scan_key"
        private const val KEY_TOUR = "quick_start_seen"
        val DATA_DIRS = listOf("projects", "sounds", "exports", "presets", "kits")
    }
}
