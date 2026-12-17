package com.beatbox.app

import com.beatbox.app.updater.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    private val releaseJson = """
        {
          "tag_name": "v1.1.0",
          "name": "Beatbox 1.1.0",
          "draft": false,
          "prerelease": false,
          "html_url": "https://github.com/1738cordless/beatbox/releases/tag/v1.1.0",
          "published_at": "2027-01-02T10:00:00Z",
          "body": "Adds swing presets and fixes export tails.",
          "assets": [
            {"name": "checksums.txt", "browser_download_url": "https://github.com/1738cordless/beatbox/releases/download/v1.1.0/checksums.txt", "size": 120},
            {"name": "Beatbox-1.1.0.apk", "browser_download_url": "https://github.com/1738cordless/beatbox/releases/download/v1.1.0/Beatbox-1.1.0.apk", "size": 4200000}
          ]
        }
    """.trimIndent()

    @Test fun normalizesTags() {
        assertEquals("1.2.3", UpdateChecker.normalizeVersion("v1.2.3"))
        assertEquals("1.2.0", UpdateChecker.normalizeVersion("1.2"))
        assertEquals("2.0.0", UpdateChecker.normalizeVersion("V2.0.0-beta.1"))
        assertNull(UpdateChecker.normalizeVersion("nightly"))
        assertNull(UpdateChecker.normalizeVersion(""))
    }

    @Test fun comparesVersionsNumerically() {
        assertTrue(UpdateChecker.isNewer("1.0.0", "1.0.1"))
        assertTrue(UpdateChecker.isNewer("1.0.0", "1.10.0"))
        assertTrue(UpdateChecker.isNewer("1.9.9", "2.0.0"))
        assertFalse(UpdateChecker.isNewer("1.1.0", "1.1.0"))
        assertFalse(UpdateChecker.isNewer("1.2.0", "1.1.9"))
        assertFalse(UpdateChecker.isNewer("1.0.0", "garbage"))
    }

    @Test fun parsesReleaseAndPicksApkAsset() {
        val r = UpdateChecker.parseRelease(releaseJson)
        assertNotNull(r)
        assertEquals("1.1.0", r!!.version)
        assertEquals("v1.1.0", r.tag)
        assertEquals(1, r.assets.size)
        val asset = UpdateChecker.pickApkAsset(r)
        assertNotNull(asset)
        assertEquals("Beatbox-1.1.0.apk", asset!!.name)
        assertTrue(asset.downloadUrl.endsWith(".apk"))
        assertEquals(4200000L, asset.sizeBytes)
    }

    @Test fun ignoresDraftsPrereleasesAndBadInput() {
        assertNull(UpdateChecker.parseRelease("{}"))
        assertNull(UpdateChecker.parseRelease("not json"))
        assertNull(UpdateChecker.parseRelease(releaseJson.replace("\"draft\": false", "\"draft\": true")))
        assertNull(UpdateChecker.parseRelease(releaseJson.replace("\"prerelease\": false", "\"prerelease\": true")))
        assertNull(UpdateChecker.parseRelease(releaseJson.replace("v1.1.0", "latest")))
    }

    @Test fun ignoresInsecureAssetUrls() {
        val http = releaseJson.replace("https://github.com/1738cordless/beatbox/releases/download", "http://example.com")
        val r = UpdateChecker.parseRelease(http)
        assertNotNull(r)
        assertTrue(r!!.assets.isEmpty())
        assertNull(UpdateChecker.pickApkAsset(r))
    }
}
