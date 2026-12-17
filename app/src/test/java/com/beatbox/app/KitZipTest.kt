package com.beatbox.app

import android.util.Log
import com.beatbox.app.audio.KitZip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Pure JVM tests for drum-kit ZIP parsing (no Android runtime needed). */
class KitZipTest {

    private fun wav(ms: Int = 60, freq: Double = 220.0, rate: Int = 22050): ByteArray {
        val n = rate * ms / 1000
        val data = ByteArray(n * 2)
        for (i in 0 until n) {
            val v = (Math.sin(2.0 * Math.PI * freq * i / rate) * 10000.0).toInt()
            data[i * 2] = (v and 0xFF).toByte()
            data[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        val out = ByteArrayOutputStream()
        val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()); h.putInt(36 + data.size); h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(1); h.putInt(rate)
        h.putInt(rate * 2); h.putShort(2); h.putShort(16)
        h.put("data".toByteArray()); h.putInt(data.size)
        out.write(h.array()); out.write(data)
        return out.toByteArray()
    }

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val bo = ByteArrayOutputStream()
        ZipOutputStream(bo).use { z ->
            for ((name, bytes) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return bo.toByteArray()
    }

    @Test fun parsesNestedFoldersAndCleansNames() {
        val bytes = zip(
            listOf(
                "My Kit/Drums/Kick_Deep.wav" to wav(freq = 120.0),
                "My Kit/Drums/snare-hit.WAV" to wav(freq = 300.0),
                "My Kit/readme.txt" to "hello".toByteArray(),
                "__MACOSX/My Kit/._Kick_Deep.wav" to wav(),
                "My Kit/" to ByteArray(0),
            )
        )
        val res = KitZip.parse("Trap Kit 2024.zip", bytes)
        assertNull(res.error)
        assertEquals("Trap Kit 2024", res.kitName)
        assertEquals(2, res.sounds.size)
        assertEquals("Kick Deep", res.sounds[0].name)
        assertEquals("snare hit", res.sounds[1].name)
        // Deterministic kit id from the archive name.
        assertEquals(res.kitId, KitZip.kitIdFor("Trap Kit 2024.zip"))
        assertTrue(res.kitId.startsWith("z"))
    }

    @Test fun rejectsTraversalAndSkipsBrokenWavs() {
        val bytes = zip(
            listOf(
                "../../evil.wav" to wav(),
                "/abs/path.wav" to wav(),
                "kit/broken.wav" to "not a wav at all".toByteArray(),
                "kit/good.wav" to wav(),
            )
        )
        val res = KitZip.parse("Safe.zip", bytes)
        assertNull(res.error)
        assertEquals(1, res.sounds.size)
        assertEquals("good", res.sounds[0].name)
        // Traversal entries were skipped, never surfaced as sounds.
        assertTrue(res.skipped >= 3)
    }

    @Test fun reportsErrorsForEmptyOrUnreadableArchives() {
        val noWav = KitZip.parse("Text.zip", zip(listOf("readme.txt" to "x".toByteArray())))
        assertNotNull(noWav.error)
        assertEquals(0, noWav.sounds.size)

        val badWavs = KitZip.parse("Broken.zip", zip(listOf("a.wav" to "nope".toByteArray())))
        assertNotNull(badWavs.error)
        assertTrue(badWavs.error!!.contains("could be read"))

        val notZip = KitZip.parse("Fake.zip", "this is not a zip".toByteArray())
        assertNotNull(notZip.error)
        assertEquals(0, notZip.sounds.size)
    }

    @Test fun duplicateSoundNamesGetDistinctLabels() {
        val bytes = zip(
            listOf(
                "kit/kick.wav" to wav(freq = 100.0),
                "kit2/kick.wav" to wav(freq = 140.0),
            )
        )
        val res = KitZip.parse("Dupes.zip", bytes)
        assertNull(res.error)
        assertEquals(listOf("kick", "kick 2"), res.sounds.map { it.name })
    }
}
