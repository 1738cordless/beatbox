package com.beatbox.app.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Writes 16-bit PCM WAV files. */
object WavEncoder {
    const val HEADER_BYTES = 44

    /** [interleaved] is stereo float PCM (L, R, L, R, ...). */
    fun encodePcm16Stereo(interleaved: FloatArray, sampleRate: Int): ByteArray {
        require(sampleRate > 0) { "sample rate must be positive" }
        require(interleaved.size % 2 == 0) { "stereo input must contain whole frames" }
        return encodePcm16(interleaved, sampleRate, channels = 2)
    }

    fun encodePcm16Mono(samples: FloatArray, sampleRate: Int): ByteArray =
        encodePcm16(samples, sampleRate, channels = 1)

    private fun encodePcm16(samples: FloatArray, sampleRate: Int, channels: Int): ByteArray {
        val dataBytes = samples.size * 2
        val buffer = ByteBuffer.allocate(HEADER_BYTES + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
        val byteRate = sampleRate * channels * 2

        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(36 + dataBytes)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16)
        buffer.putShort(1) // PCM
        buffer.putShort(channels.toShort())
        buffer.putInt(sampleRate)
        buffer.putInt(byteRate)
        buffer.putShort((channels * 2).toShort())
        buffer.putShort(16)
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataBytes)

        for (s in samples) {
            val clamped = when {
                s.isNaN() -> 0f
                s > 1f -> 1f
                s < -1f -> -1f
                else -> s
            }
            buffer.putShort((clamped * 32767f).toInt().toShort())
        }
        return buffer.array()
    }
}
