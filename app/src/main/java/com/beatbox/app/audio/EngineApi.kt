package com.beatbox.app.audio

/**
 * The audio surface the UI layer talks to. [AudioEngine] is the real JNI
 * implementation; tests substitute an in-process fake through
 * BeatboxViewModel.engineFactory.
 */
interface EngineApi {
    val isCreated: Boolean
    fun create()
    fun destroy()
    fun start(): Int
    fun stop()
    fun status(): EngineStatus?
    fun sampleRate(): Int
    fun createSound(): Int
    fun loadSound(nativeId: Int, pcm: FloatArray, sourceRate: Int, chokeGroup: Int)
    fun setRowSound(row: Int, nativeId: Int, chokeGroup: Int)
    fun setRowGain(row: Int, gain: Float)
    fun setRowPan(row: Int, pan: Float)
    fun setRowMute(row: Int, mute: Boolean)
    fun setRowParams(row: Int, semitone: Int, trimMs: Int, attackMs: Int, releaseMs: Int, cutoffHz: Int, drive: Float, reverse: Boolean)
    fun setRowRepeat(row: Int, active: Boolean)

    /**
     * Uploads one pattern slot (0..7). [velocity], [semis] and [nudges] are flat
     * ROWS*STEPS arrays (velocity 0 = empty cell). [notes] holds flat 5-int
     * records per 808 note: startTick, lengthTicks, semis, slide(0/1), velocityMilli.
     */
    fun setPattern(index: Int, velocity: FloatArray, semis: IntArray, nudges: IntArray, notes: IntArray)

    /** Arrangement: [order] holds pattern indices or -1 for an empty bar. */
    fun setSong(order: IntArray, songMode: Boolean, activePattern: Int)

    fun setTempo(bpm: Float)
    fun setSwing(swing: Float)
    fun setPlaying(playing: Boolean)
    fun currentStep(): Int
    fun currentBar(): Int
    fun triggerRow(row: Int, velocity: Float, semis: Int, eventTimeNanos: Long)
    fun triggerSound(nativeId: Int, velocity: Float, chokeGroup: Int, eventTimeNanos: Long)
    fun drainTrace(): LongArray
    /** Per-row peak levels of the last rendered block (0..~1.5), for the mixer meters. */
    fun getLevels(): FloatArray
    /** Offline stereo render of the current loop region (pattern or song) repeated [loops] times. */
    fun renderOffline(bpm: Float, swing: Float, loops: Int, tailSeconds: Float): FloatArray
}
