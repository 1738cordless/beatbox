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
    var currentBarValue = -1
    var currentTempo = 140f
    var currentSwing = 50f

    // Pattern slots
    val patterns = HashMap<Int, FloatArray>()
    val patternSemis = HashMap<Int, IntArray>()
    val patternNotes = HashMap<Int, IntArray>()
    var songOrder: IntArray = IntArray(0)
    var songMode = false
    var activePattern = 0

    val rowSounds = IntArray(8) { -1 }
    val rowGains = FloatArray(8) { 1f }
    val rowPans = FloatArray(8) { 0f }
    val rowMutes = BooleanArray(8)
    val rowSemitones = IntArray(8)
    val rowParams = ArrayList<IntArray>() // semitone, trim, attack, release, cutoff, drive*100, reverse
    val rowRepeats = BooleanArray(8)
    val repeatLog = ArrayList<Int>()
    val triggeredRows = ArrayList<Triple<Int, Float, Int>>()
    val triggeredSounds = ArrayList<Int>()
    var soundsCreated = 0
    var soundLoads = 0
    var offlineCalls = 0
    var lastOfflineLoops = 0
    var failStartWith = 0
    var xRuns = 0
    var levelValues = FloatArray(8)

    init {
        for (r in 0 until 8) rowParams.add(IntArray(7))
    }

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
        currentBarValue = -1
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

    override fun setRowPan(row: Int, pan: Float) {
        rowPans[row] = pan
    }

    override fun setRowMute(row: Int, mute: Boolean) {
        rowMutes[row] = mute
    }

    override fun setRowParams(row: Int, semitone: Int, trimMs: Int, attackMs: Int, releaseMs: Int, cutoffHz: Int, drive: Float, reverse: Boolean) {
        rowParams[row] = intArrayOf(semitone, trimMs, attackMs, releaseMs, cutoffHz, (drive * 100).toInt(), if (reverse) 1 else 0)
    }

    override fun setRowRepeat(row: Int, active: Boolean) {
        rowRepeats[row] = active
        if (active) repeatLog.add(row)
    }

    override fun setPattern(index: Int, velocity: FloatArray, semis: IntArray, nudges: IntArray, notes: IntArray) {
        patterns[index] = velocity.copyOf()
        patternSemis[index] = semis.copyOf()
        patternNotes[index] = notes.copyOf()
    }

    override fun setSong(order: IntArray, songMode: Boolean, activePattern: Int) {
        songOrder = order.copyOf()
        this.songMode = songMode
        this.activePattern = activePattern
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
        currentBarValue = if (playing) 0 else -1
    }

    override fun currentStep(): Int = step

    override fun currentBar(): Int = currentBarValue

    override fun triggerRow(row: Int, velocity: Float, semis: Int, eventTimeNanos: Long) {
        triggeredRows.add(Triple(row, velocity, semis))
    }

    override fun triggerSound(nativeId: Int, velocity: Float, chokeGroup: Int, eventTimeNanos: Long) {
        triggeredSounds.add(nativeId)
    }

    override fun drainTrace(): LongArray = LongArray(0)

    override fun getLevels(): FloatArray = levelValues.copyOf()

    override fun renderOffline(bpm: Float, swing: Float, loops: Int, tailSeconds: Float): FloatArray {
        offlineCalls++
        lastOfflineLoops = loops
        val frames = 48000
        val out = FloatArray(frames * 2)
        for (i in 0 until frames) {
            val v = (0.5 * sin(2 * PI * 110.0 * i / 48000.0)).toFloat()
            out[i * 2] = v
            out[i * 2 + 1] = v
        }
        return out
    }

    fun patternOf(index: Int): FloatArray = patterns[index] ?: FloatArray(128)

    fun hasHit(row: Int, step: Int, pattern: Int = activePattern): Boolean = patternOf(pattern)[row * 16 + step] > 0f

    fun hitCount(pattern: Int = activePattern): Int = patternOf(pattern).count { it > 0f }

    fun noteCount(pattern: Int = activePattern): Int = (patternNotes[pattern]?.size ?: 0) / 6
}

val UI_DEFAULT_TEST_PATTERN_INDEX = 0
