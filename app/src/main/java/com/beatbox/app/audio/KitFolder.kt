package com.beatbox.app.audio

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * "Kit Zips" folder handling. Beatbox loads every drum-kit `.zip` it finds in
 * the kits folder and installs each one as a kit. Two sources are supported:
 *
 *  - the default drop folder inside the app's external files directory:
 *    `Android/data/com.beatbox.app/files/Kit Zips` (copy ZIPs there over USB or
 *    with a file manager), and
 *  - any folder the user picks with the system folder picker (Storage Access
 *    Framework) — e.g. `Download/Beatbox Kits` or an SD-card folder.
 *
 * When a custom folder is chosen it is used instead of the default folder.
 */
object KitFolder {
    const val DEFAULT_DIR_NAME = "Kit Zips"
    private const val MAX_ZIP_BYTES = 48 * 1024 * 1024
    private const val MAX_ZIPS = 64

    data class ZipEntryData(val name: String, val bytes: ByteArray)

    /** Creates (on demand) and returns the default drop folder, or null if external storage is unavailable. */
    fun defaultDir(context: Context): File? {
        val base = try {
            context.getExternalFilesDir(null)
        } catch (_: Exception) {
            null
        } ?: return null
        val dir = File(base, DEFAULT_DIR_NAME)
        if (!dir.exists()) {
            try {
                dir.mkdirs()
            } catch (_: Exception) {
            }
        }
        return dir
    }

    /** Human-readable description of the active kits folder for Settings and the kit menu. */
    fun label(context: Context, safUri: String?): String {
        if (safUri != null) {
            val name = safTreeName(context, Uri.parse(safUri))
            if (name != null) return name
        }
        return "$DEFAULT_DIR_NAME (app folder)"
    }

    /** Every ZIP in the default drop folder (sorted by name). */
    fun readDefaultZips(context: Context): List<ZipEntryData> {
        val dir = defaultDir(context) ?: return emptyList()
        val files = dir.listFiles() ?: return emptyList()
        return readFiles(files.filter { it.isFile && it.name.lowercase().endsWith(".zip") }.sortedBy { it.name })
    }

    fun defaultFingerprint(context: Context): String {
        val dir = defaultDir(context) ?: return "none"
        val files = dir.listFiles()?.filter { it.isFile && it.name.lowercase().endsWith(".zip") }?.sortedBy { it.name } ?: emptyList()
        return "default|" + files.joinToString(";") { "${it.name}:${it.length()}:${it.lastModified()}" }
    }

    /** Every ZIP directly inside a SAF tree folder (sorted by name). */
    fun readTreeZips(context: Context, treeUri: Uri): List<ZipEntryData> {
        val out = ArrayList<ZipEntryData>()
        val resolver = context.contentResolver
        val treeDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Exception) {
            return out
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
        val children = ArrayList<Pair<String, String>>() // (docId, name)
        try {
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
                    val id = c.getString(0) ?: continue
                    val name = c.getString(1) ?: continue
                    val mime = c.getString(2) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    if (name.lowercase().endsWith(".zip")) children.add(id to name)
                }
            }
        } catch (_: Exception) {
            return out
        }
        children.sortBy { it.second }
        for ((docId, name) in children) {
            if (out.size >= MAX_ZIPS) break
            try {
                val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val bytes = resolver.openInputStream(docUri)?.use { readCapped(it, MAX_ZIP_BYTES) } ?: continue
                out.add(ZipEntryData(name, bytes))
            } catch (_: Exception) {
                // Skip unreadable files; scan continues.
            }
        }
        return out
    }

    fun treeFingerprint(context: Context, treeUri: Uri): String {
        val resolver = context.contentResolver
        val sb = StringBuilder("tree|").append(treeUri.toString())
        try {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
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
                val rows = ArrayList<String>()
                while (c.moveToNext()) {
                    val name = c.getString(0) ?: continue
                    if (!name.lowercase().endsWith(".zip")) continue
                    rows.add("$name:${c.getLong(1)}:${c.getLong(2)}")
                }
                rows.sort()
                sb.append('|').append(rows.joinToString(";"))
            }
        } catch (_: Exception) {
        }
        return sb.toString()
    }

    private fun safTreeName(context: Context, treeUri: Uri): String? {
        return try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null, null, null,
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        } catch (_: Exception) {
            null
        }
    }

    private fun readFiles(files: List<File>): List<ZipEntryData> {
        val out = ArrayList<ZipEntryData>()
        for (f in files) {
            if (out.size >= MAX_ZIPS) break
            try {
                if (f.length() > MAX_ZIP_BYTES) continue
                val bytes = f.inputStream().use { readCapped(it, MAX_ZIP_BYTES) } ?: continue
                out.add(ZipEntryData(f.name, bytes))
            } catch (_: Exception) {
            }
        }
        return out
    }

    private fun readCapped(input: java.io.InputStream, limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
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
}
