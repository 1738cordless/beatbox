package com.beatbox.app.audio

class WavDecodeException(message: String) : Exception(message)

data class DecodedAudio(val samples: FloatArray, val sampleRate: Int)

/**
 * Minimal, strict RIFF/WAVE reader for kit sounds.
 * Supports uncompressed PCM (8/16/24/32-bit), IEEE float (32/64-bit) and
 * WAVE_FORMAT_EXTENSIBLE, any channel count up to 8, downmixed to mono.
 */
object WavDecoder {
    const val MAX_SOURCE_SECONDS = 30
    const val MAX_FILE_BYTES = 40 * 1024 * 1024

    fun decode(bytes: ByteArray): DecodedAudio {
        if (bytes.size > MAX_FILE_BYTES) throw WavDecodeException("File is larger than 40 MB")
        if (bytes.size < 44) throw WavDecodeException("File is too small to be a WAV")
        if (!matches(bytes, 0, "RIFF") || !matches(bytes, 8, "WAVE")) {
            throw WavDecodeException("Not a WAV file (missing RIFF/WAVE header)")
        }

        var format = -1
        var channels = 0
        var sampleRate = 0
        var bits = 0
        var dataOffset = -1
        var dataSize = 0

        var pos = 12
        while (pos + 8 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val size = le32(bytes, pos + 4)
            val body = pos + 8
            if (size < 0 || body + size > bytes.size) {
                if (id == "data") {
                    // Truncated data chunk: use what is actually present.
                    dataSize = bytes.size - body
                    dataOffset = body
                    break
                }
                throw WavDecodeException("WAV chunk '$id' is truncated")
            }
            when (id) {
                "fmt " -> {
                    if (size < 16) throw WavDecodeException("WAV format chunk is too short")
                    var fmt = le16(bytes, body)
                    channels = le16(bytes, body + 2)
                    sampleRate = le32(bytes, body + 4)
                    bits = le16(bytes, body + 14)
                    if (fmt == 0xFFFE) {
                        // WAVE_FORMAT_EXTENSIBLE: the real format tag is the first
                        // two bytes of the SubFormat GUID at offset 24.
                        if (size < 40) throw WavDecodeException("WAV extensible format chunk is too short")
                        fmt = le16(bytes, body + 24)
                    }
                    format = fmt
                }
                "data" -> {
                    dataOffset = body
                    dataSize = size
                }
            }
            pos = body + size + (size and 1)
        }

        if (format < 0) throw WavDecodeException("WAV has no format chunk")
        if (dataOffset < 0 || dataSize <= 0) throw WavDecodeException("WAV contains no audio data")
        if (channels !in 1..8) throw WavDecodeException("WAV has an unsupported channel count ($channels)")
        if (sampleRate !in 8000..192000) throw WavDecodeException("WAV sample rate ($sampleRate Hz) is not supported")

        val bytesPerSample: Int
        when (format) {
            1 -> {
                if (bits !in listOf(8, 16, 24, 32)) {
                    throw WavDecodeException("WAV bit depth ($bits-bit) is not supported")
                }
                bytesPerSample = bits / 8
            }
            3 -> {
                if (bits != 32 && bits != 64) throw WavDecodeException("WAV float depth ($bits-bit) is not supported")
                bytesPerSample = bits / 8
            }
            else -> throw WavDecodeException("WAV uses unsupported compression (format $format). Use uncompressed PCM or float WAVs.")
        }

        val frameBytes = bytesPerSample * channels
        val frames = dataSize / frameBytes
        if (frames <= 0) throw WavDecodeException("WAV contains no audio frames")
        if (frames > sampleRate.toLong() * MAX_SOURCE_SECONDS) {
            throw WavDecodeException("WAV is longer than $MAX_SOURCE_SECONDS seconds")
        }

        val out = FloatArray(frames)
        val data = java.nio.ByteBuffer.wrap(bytes, dataOffset, frames * frameBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        var i = 0
        while (i < frames) {
            var sum = 0f
            for (c in 0 until channels) {
                val v = when {
                    format == 3 && bits == 32 -> {
                        val f = data.float
                        if (!f.isFinite()) throw WavDecodeException("WAV contains invalid float samples")
                        f
                    }
                    format == 3 -> data.double.toFloat().also {
                        if (!it.isFinite()) throw WavDecodeException("WAV contains invalid float samples")
                    }
                    bits == 8 -> (data.get().toInt() and 0xFF) / 128f - 1f
                    bits == 16 -> data.short / 32768f
                    bits == 24 -> {
                        val b0 = data.get().toInt() and 0xFF
                        val b1 = data.get().toInt() and 0xFF
                        val b2 = data.get()
                        val v = b0 or (b1 shl 8) or (b2.toInt() shl 16)
                        v / 8388608f
                    }
                    else -> data.int / 2147483648f
                }
                sum += v
            }
            out[i] = sum / channels
            i++
        }
        return DecodedAudio(out, sampleRate)
    }

    private fun matches(b: ByteArray, offset: Int, text: String): Boolean {
        if (offset + text.length > b.size) return false
        for (i in text.indices) if (b[offset + i].toInt().toChar() != text[i]) return false
        return true
    }

    private fun le16(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)

    private fun le32(b: ByteArray, o: Int): Int =
        (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8) or
            ((b[o + 2].toInt() and 0xFF) shl 16) or ((b[o + 3].toInt() and 0xFF) shl 24)
}
