package com.beatbox.app.audio

/**
 * Raw JNI surface for the C++ engine. Every method is called on the main
 * thread except sound loading and offline rendering, which run on IO threads.
 */
object NativeEngine {
    init {
        System.loadLibrary("beatbox_engine")
    }

    external fun nativeCreate(): Long
    external fun nativeDestroy(handle: Long)
    external fun nativeStart(handle: Long): Int
    external fun nativeStop(handle: Long)
    external fun nativeGetStatus(handle: Long): IntArray
    external fun nativeCreateSound(handle: Long): Int
    external fun nativeLoadSound(handle: Long, id: Int, pcm: FloatArray, sourceRate: Int, chokeGroup: Int)
    external fun nativeSetRowSound(handle: Long, row: Int, soundId: Int, chokeGroup: Int)
    external fun nativeSetRowGain(handle: Long, row: Int, gain: Float)
    external fun nativeSetRowPan(handle: Long, row: Int, pan: Float)
    external fun nativeSetRowMute(handle: Long, row: Int, mute: Boolean)
    external fun nativeSetRowParams(
        handle: Long,
        row: Int,
        semitone: Int,
        trimMs: Int,
        attackMs: Int,
        releaseMs: Int,
        cutoffHz: Int,
        drive: Float,
        reverse: Boolean,
    )
    external fun nativeSetRowRepeat(handle: Long, row: Int, active: Boolean)
    external fun nativeSetPattern(
        handle: Long,
        index: Int,
        velocity: FloatArray,
        semis: IntArray,
        nudges: IntArray,
        notes: IntArray,
    )
    external fun nativeSetSong(handle: Long, order: IntArray, songMode: Boolean, activePattern: Int)
    external fun nativeSetTempo(handle: Long, bpm: Float)
    external fun nativeSetSwing(handle: Long, swing: Float)
    external fun nativeSetPlaying(handle: Long, playing: Boolean)
    external fun nativeCurrentStep(handle: Long): Int
    external fun nativeCurrentBar(handle: Long): Int
    external fun nativeTriggerRow(handle: Long, row: Int, velocity: Float, semis: Int, eventTimeNanos: Long)
    external fun nativeTriggerSound(handle: Long, soundId: Int, velocity: Float, chokeGroup: Int, eventTimeNanos: Long)
    external fun nativeDrainTrace(handle: Long): LongArray
    external fun nativeGetLevels(handle: Long): FloatArray
    external fun nativeRenderOffline(handle: Long, bpm: Float, swing: Float, loops: Int, tailSeconds: Float): FloatArray
    external fun nativeSampleRate(handle: Long): Int
}
