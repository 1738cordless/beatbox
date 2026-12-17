package com.beatbox.app.updater

import org.json.JSONObject

data class ReleaseAsset(val name: String, val downloadUrl: String, val sizeBytes: Long)

data class ReleaseInfo(
    val tag: String,
    val version: String,
    val notes: String,
    val htmlUrl: String,
    val assets: List<ReleaseAsset>,
    val publishedAt: String,
)

/** Pure helpers for the GitHub release based updater (unit-testable on the JVM). */
object UpdateChecker {
    const val REPO = "1738cordless/beatbox"
    const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"

    /** Parses the GitHub "latest release" payload. Returns null for invalid, draft or prerelease entries. */
    fun parseRelease(json: String): ReleaseInfo? {
        return try {
            val o = JSONObject(json)
            if (o.optBoolean("draft", false) || o.optBoolean("prerelease", false)) return null
            val tag = o.optString("tag_name").trim()
            if (tag.isEmpty()) return null
            val version = normalizeVersion(tag) ?: return null
            val assets = ArrayList<ReleaseAsset>()
            val arr = o.optJSONArray("assets")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val a = arr.getJSONObject(i)
                    val name = a.optString("name")
                    val url = a.optString("browser_download_url")
                    if (name.endsWith(".apk", ignoreCase = true) && url.startsWith("https://")) {
                        assets.add(ReleaseAsset(name, url, a.optLong("size", 0L)))
                    }
                }
            }
            ReleaseInfo(
                tag = tag,
                version = version,
                notes = o.optString("body", ""),
                htmlUrl = o.optString("html_url", "https://github.com/$REPO/releases"),
                assets = assets,
                publishedAt = o.optString("published_at", ""),
            )
        } catch (_: Exception) {
            null
        }
    }

    /** "v1.2.3", "1.2" -> "1.2.3" / "1.2.0". Returns null when the tag is not numeric. */
    fun normalizeVersion(tag: String): String? {
        val t = tag.trim().removePrefix("v").removePrefix("V")
        val core = t.split('-', '+')[0]
        val parts = core.split('.')
        if (parts.isEmpty()) return null
        val nums = ArrayList<Int>()
        for (p in parts) {
            if (p.isEmpty() || p.any { !it.isDigit() }) return null
            nums.add(p.toIntOrNull() ?: return null)
        }
        while (nums.size < 3) nums.add(0)
        return "${nums[0]}.${nums[1]}.${nums[2]}"
    }

    /** True when [remote] is strictly newer than [current]. Unparseable input is never newer. */
    fun isNewer(current: String, remote: String): Boolean {
        val c = normalizeVersion(current)?.split('.')?.map { it.toInt() } ?: return false
        val r = normalizeVersion(remote)?.split('.')?.map { it.toInt() } ?: return false
        for (i in 0 until 3) {
            if (r[i] != c[i]) return r[i] > c[i]
        }
        return false
    }

    fun pickApkAsset(release: ReleaseInfo): ReleaseAsset? = release.assets.firstOrNull()
}
