package com.beatbox.app.audio

/** Thread-safe JNI wrapper around the native engine handle. */
class AudioEngine : EngineApi {
    private var handle: Long = 0L

    override val isCreated: Boolean
        get() = handle != 0L

    override fun create() {
        if (handle == 0L) handle = NativeEngine.nativeCreate()
    }

    override fun destroy() {
        val h = handle
        if (h != 0L) {
            handle = 0L
            NativeEngine.nativeDestroy(h)
        }
    }

    /** Returns 0 on success or an Oboe result code. */
    override fun start(): Int = handle.takeIf { it != 0L }?.let { NativeEngine.nativeStart(it) } ?: -1

    override fun stop() {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeStop(it) }
    }

    override fun status(): EngineStatus? {
        val h = handle
        if (h == 0L) return null
        val v = NativeEngine.nativeGetStatus(h)
        if (v.size < 8) return null
        return EngineStatus(
            state = v[0],
            sampleRate = v[1],
            framesPerBurst = v[2],
            sharingMode = v[3],
            performanceMode = v[4],
            xRuns = v[5],
            bufferFrames = v[6],
            lastResult = v[7],
        )
    }

    override fun sampleRate(): Int = handle.takeIf { it != 0L }?.let { NativeEngine.nativeSampleRate(it) } ?: 48000

    override fun createSound(): Int = handle.takeIf { it != 0L }?.let { NativeEngine.nativeCreateSound(it) } ?: -1

    override fun loadSound(nativeId: Int, pcm: FloatArray, sourceRate: Int, chokeGroup: Int) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeLoadSound(it, nativeId, pcm, sourceRate, chokeGroup) }
    }

    override fun setRowSound(row: Int, nativeId: Int, chokeGroup: Int) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeSetRowSound(it, row, nativeId, chokeGroup) }
    }

    override fun setRowGain(row: Int, gain: Float) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeSetRowGain(it, row, gain) }
    }

    override fun setRowPan(row: Int, pan: Float) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeSetRowPan(it, row, pan) }
    }

    override fun setRowMute(row: Int, mute: Boolean) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeSetRowMute(it, row, mute) }
    }

    override fun setRowParams(
        row: Int,
        semitone: Int,
        trimMs: Int,
        attackMs: Int,
        releaseMs: Int,
        cutoffHz: Int,
        drive: Float,
        reverse: Boolean,
    ) {
        handle.takeIf { it != 0L }?.let {
            NativeEngine.nativeSetRowParams(it, row, semitone, trimMs, attackMs, releaseMs, cutoffHz, drive, reverse)
        }
    }

    override fun setRowRepeat(row: Int, active: Boolean) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeSetRowRepeat(it, row, active) }
    }

    override fun setPattern(index: Int, velocity: FloatArray, semis: IntArray, nudges: IntArray, notes: IntArray) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeSetPattern(it, index, velocity, semis, nudges, notes) }
    }

    override fun setSong(order: IntArray, songMode: Boolean, activePattern: Int) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeSetSong(it, order, songMode, activePattern) }
    }

    override fun setTempo(bpm: Float) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeSetTempo(it, bpm) }
    }

    override fun setSwing(swing: Float) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeSetSwing(it, swing) }
    }

    override fun setPlaying(playing: Boolean) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeSetPlaying(it, playing) }
    }

    override fun currentStep(): Int = handle.takeIf { it != 0L }?.let { NativeEngine.nativeCurrentStep(it) } ?: -1

    override fun currentBar(): Int = handle.takeIf { it != 0L }?.let { NativeEngine.nativeCurrentBar(it) } ?: -1

    override fun triggerRow(row: Int, velocity: Float, semis: Int, eventTimeNanos: Long) {
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeTriggerRow(it, row, velocity, semis, eventTimeNanos) }
    }

    override fun triggerSound(nativeId: Int, velocity: Float, chokeGroup: Int, eventTimeNanos: Long) {
        handle.takeIf { it != 0L }?.let {
            NativeEngine.nativeTriggerSound(it, nativeId, velocity, chokeGroup, eventTimeNanos)
        }
    }

    /** Returns flat tuples: inputNs, renderNs, blockOffsetFrames, row. */
    override fun drainTrace(): LongArray = handle.takeIf { it != 0L }?.let { NativeEngine.nativeDrainTrace(it) } ?: LongArray(0)

    override fun getLevels(): FloatArray = handle.takeIf { it != 0L }?.let { NativeEngine.nativeGetLevels(it) } ?: FloatArray(8)

    /** Offline stereo render of the current pattern/song loop. Interleaved float frames. */
    override fun renderOffline(bpm: Float, swing: Float, loops: Int, tailSeconds: Float): FloatArray =
        handle.takeIf { it != 0L }?.let { NativeEngine.nativeRenderOffline(it, bpm, swing, loops, tailSeconds) }
            ?: FloatArray(0)
}

data class EngineStatus(
    val state: Int,
    val sampleRate: Int,
    val framesPerBurst: Int,
    val sharingMode: Int,
    val performanceMode: Int,
    val xRuns: Int,
    val bufferFrames: Int,
    val lastResult: Int,
) {
    val ready: Boolean get() = state == STATE_READY

    // Oboe enum values: SharingMode Exclusive=0, Shared=1;
    // PerformanceMode None=10, PowerSaving=11, LowLatency=12.
    val sharingLabel: String
        get() = when (sharingMode) {
            0 -> "Exclusive"
            else -> "Shared"
        }

    val performanceLabel: String
        get() = when (performanceMode) {
            12 -> "Low latency"
            11 -> "Power saving"
            else -> "None"
        }

    companion object {
        const val STATE_STOPPED = 0
        const val STATE_STARTING = 1
        const val STATE_READY = 2
        const val STATE_ERROR = 3
        const val STATE_RECONNECTING = 4
    }
}
