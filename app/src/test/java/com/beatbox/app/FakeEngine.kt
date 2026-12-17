package com.beatbox.app

import com.beatbox.app.audio.EngineApi
import com.beatbox.app.audio.EngineStatus
import kotlin.math.PI
import kotlin.math.sin

/** In-process stand-in for the JNI engine so UI flows can run under Robolectric. */
class FakeEngine : EngineApi {
    override var isCreated = false
    var startCount = 0
    var playingNow = false
    var step = -1
    var currentTempo = 140f
    var currentSwing = 50f
    var pattern: FloatArray = FloatArray(96)
    val semis: IntArray = IntArray(96)
    val nudges: IntArray = IntArray(96)
    val rowSounds = IntArray(6) { -1 }
    val rowGains = FloatArray(6) { 1f }
    val rowMutes = BooleanArray(6)
    val triggeredRows = ArrayList<Triple<Int, Float, Int>>()
    val triggeredSounds = ArrayList<Int>()
    var soundsCreated = 0
    var soundLoads = 0
    var offlineCalls = 0
    var failStartWith = 0
    var xRuns = 0

    override fun create() {
        isCreated = true
    }

    override fun destroy() {
        isCreated = false
    }

    override fun start(): Int {
        if (failStartWith != 0) return failStartWith
        startCount++
        return 0
    }

    override fun stop() {
        playingNow = false
        step = -1
    }

    override fun status(): EngineStatus = EngineStatus(2, 48000, 192, 0, 12, xRuns, 384, 0)

    override fun sampleRate(): Int = 48000

    override fun createSound(): Int = soundsCreated++

    override fun loadSound(nativeId: Int, pcm: FloatArray, sourceRate: Int, chokeGroup: Int) {
        soundLoads++
    }

    override fun setRowSound(row: Int, nativeId: Int, chokeGroup: Int) {
        rowSounds[row] = nativeId
    }

    override fun setRowGain(row: Int, gain: Float) {
        rowGains[row] = gain
    }

    override fun setRowMute(row: Int, mute: Boolean) {
        rowMutes[row] = mute
    }

    override fun commitPattern(velocity: FloatArray, semis: IntArray, nudges: IntArray) {
        pattern = velocity.copyOf()
        System.arraycopy(semis, 0, this.semis, 0, 96)
        System.arraycopy(nudges, 0, this.nudges, 0, 96)
    }

    override fun setTempo(bpm: Float) {
        currentTempo = bpm
    }

    override fun setSwing(swing: Float) {
        currentSwing = swing
    }

    override fun setPlaying(playing: Boolean) {
        playingNow = playing
        step = if (playing) 0 else -1
    }

    override fun currentStep(): Int = step

    override fun triggerRow(row: Int, velocity: Float, semis: Int, eventTimeNanos: Long) {
        triggeredRows.add(Triple(row, velocity, semis))
    }

    override fun triggerSound(nativeId: Int, velocity: Float, chokeGroup: Int, eventTimeNanos: Long) {
        triggeredSounds.add(nativeId)
    }

    override fun drainTrace(): LongArray = LongArray(0)

    override fun renderOffline(bpm: Float, swing: Float, loops: Int, tailSeconds: Float): FloatArray {
        offlineCalls++
        val frames = 48000
        val out = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val v = (0.5 * sin(2 * PI * 110.0 * i / 48000.0)).toFloat()
            out[i * 2] = v
            out[i * 2 + 1] = v
        }
        return out
    }

    fun hitCount(): Int = pattern.count { it > 0f }

    fun hasHit(row: Int, step: Int): Boolean = pattern[row * 16 + step] > 0f
}
