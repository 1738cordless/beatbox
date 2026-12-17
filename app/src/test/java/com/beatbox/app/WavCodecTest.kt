package com.beatbox.app

import com.beatbox.app.audio.WavDecodeException
import com.beatbox.app.audio.WavDecoder
import com.beatbox.app.audio.WavEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class WavCodecTest {
    @Test fun stereoRoundTripIsSampleAccurate() {
        val n = 480
        val src = FloatArray(n * 2)
        for (i in 0 until n) {
            src[i * 2] = (0.8 * sin(2 * PI * 220.0 * i / 48000.0)).toFloat()
            src[i * 2 + 1] = (0.4 * sin(2 * PI * 330.0 * i / 48000.0)).toFloat()
        }
        val wav = WavEncoder.encodePcm16Stereo(src, 48000)
        assertEquals(44 + n * 2 * 2, wav.size)
        val dec = WavDecoder.decode(wav)
        assertEquals(48000, dec.sampleRate)
        assertEquals(n, dec.samples.size)
        var maxErr = 0f
        for (i in 0 until n) {
            val expected = (src[i * 2] + src[i * 2 + 1]) / 2f
            maxErr = maxOf(maxErr, kotlin.math.abs(dec.samples[i] - expected))
        }
        assertTrue("downmix error too large: $maxErr", maxErr < 0.001f)
    }

    @Test fun monoPcm16RoundTrip() {
        val samples = floatArrayOf(0f, 0.5f, -0.5f, 0.25f, -0.25f)
        val wav = WavEncoder.encodePcm16Mono(samples, 44100)
        val dec = WavDecoder.decode(wav)
        assertEquals(44100, dec.sampleRate)
        assertEquals(samples.size, dec.samples.size)
        for (i in samples.indices) assertEquals(samples[i], dec.samples[i], 0.001f)
    }

    @Test fun decodesEightBitUnsigned() {
        val wav = buildWav(format = 1, channels = 1, rate = 22050, bits = 8, data = byteArrayOf(0, 128.toByte(), 255.toByte()))
        val dec = WavDecoder.decode(wav)
        assertEquals(22050, dec.sampleRate)
        assertEquals(3, dec.samples.size)
        assertEquals(-1f, dec.samples[0], 0.01f)
        assertEquals(0f, dec.samples[1], 0.01f)
        assertEquals(0.99f, dec.samples[2], 0.02f)
    }

    @Test fun decodes24Bit() {
        // 0x400000 = +0.5, 0xC00000 = -0.5
        val data = byteArrayOf(0, 0, 0x40, 0, 0, 0xC0.toByte())
        val wav = buildWav(format = 1, channels = 1, rate = 48000, bits = 24, data = data)
        val dec = WavDecoder.decode(wav)
        assertEquals(0.5f, dec.samples[0], 0.001f)
        assertEquals(-0.5f, dec.samples[1], 0.001f)
    }

    @Test fun decodesFloat32() {
        val bb = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        bb.putFloat(0.75f).putFloat(-0.25f)
        val wav = buildWav(format = 3, channels = 1, rate = 48000, bits = 32, data = bb.array())
        val dec = WavDecoder.decode(wav)
        assertEquals(0.75f, dec.samples[0], 0.0001f)
        assertEquals(-0.25f, dec.samples[1], 0.0001f)
    }

    @Test fun decodesExtensiblePcm() {
        val payload = ByteBuffer.allocate(16 + 4 + 2).order(ByteOrder.LITTLE_ENDIAN)
        // sample 0.5 as 16-bit
        payload.putShort(16384)
        val fmt = ByteBuffer.allocate(40).order(ByteOrder.LITTLE_ENDIAN)
        fmt.putShort(0xFFFE.toShort()) // WAVE_FORMAT_EXTENSIBLE
        fmt.putShort(1) // mono
        fmt.putInt(48000)
        fmt.putInt(96000)
        fmt.putShort(2)
        fmt.putShort(16)
        fmt.putShort(22) // cbSize
        fmt.putShort(16) // valid bits
        fmt.putInt(4) // channel mask
        fmt.putShort(1) // PCM subformat GUID
        fmt.putShort(0); fmt.putInt(0); fmt.putInt(0x10); fmt.putInt(0x80000000.toInt())
        val wav = assemble(fmt.array(), payload.array())
        val dec = WavDecoder.decode(wav)
        assertEquals(0.5f, dec.samples[0], 0.001f)
    }

    @Test fun rejectsGarbageAndUnsupportedFormats() {
        assertThrows(WavDecodeException::class.java) { WavDecoder.decode(ByteArray(100)) }
        assertThrows(WavDecodeException::class.java) {
            WavDecoder.decode(buildWav(format = 2, channels = 1, rate = 48000, bits = 4, data = byteArrayOf(1, 2, 3, 4)))
        }
        assertThrows(WavDecodeException::class.java) {
            WavDecoder.decode(buildWav(format = 1, channels = 1, rate = 100, bits = 16, data = byteArrayOf(0, 0)))
        }
        assertThrows(WavDecodeException::class.java) {
            WavDecoder.decode(buildWav(format = 1, channels = 1, rate = 48000, bits = 16, data = ByteArray(0)))
        }
    }

    @Test fun truncatedDataChunkUsesAvailableBytes() {
        val full = WavEncoder.encodePcm16Mono(FloatArray(100) { 0.5f }, 48000)
        val truncated = full.copyOf(full.size - 40)
        val dec = WavDecoder.decode(truncated)
        assertEquals(80, dec.samples.size)
    }

    private fun buildWav(format: Int, channels: Int, rate: Int, bits: Int, data: ByteArray): ByteArray {
        val fmt = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        fmt.putShort(format.toShort())
        fmt.putShort(channels.toShort())
        fmt.putInt(rate)
        fmt.putInt(rate * channels * bits / 8)
        fmt.putShort((channels * bits / 8).toShort())
        fmt.putShort(bits.toShort())
        return assemble(fmt.array(), data)
    }

    private fun assemble(fmt: ByteArray, dataChunk: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        val header = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray()).putInt(0).put("WAVE".toByteArray())
        out.write(header.array())
        val fmtHeader = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        fmtHeader.put("fmt ".toByteArray()).putInt(fmt.size)
        out.write(fmtHeader.array())
        out.write(fmt)
        val dataHeader = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
        dataHeader.put("data".toByteArray()).putInt(dataChunk.size)
        out.write(dataHeader.array())
        out.write(dataChunk)
        return out.toByteArray()
    }
}
