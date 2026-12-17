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
    fun setRowMute(row: Int, mute: Boolean)
    fun commitPattern(velocity: FloatArray, semis: IntArray, nudges: IntArray)
    fun setTempo(bpm: Float)
    fun setSwing(swing: Float)
    fun setPlaying(playing: Boolean)
    fun currentStep(): Int
    fun triggerRow(row: Int, velocity: Float, semis: Int, eventTimeNanos: Long)
    fun triggerSound(nativeId: Int, velocity: Float, chokeGroup: Int, eventTimeNanos: Long)
    fun drainTrace(): LongArray
    fun renderOffline(bpm: Float, swing: Float, loops: Int, tailSeconds: Float): FloatArray
}
