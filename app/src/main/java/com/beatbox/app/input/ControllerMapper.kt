package com.beatbox.app.input

enum class PadButton {
    A, B, X, Y, UP, DOWN, LEFT, RIGHT, L1, R1, L2, R2, START, SELECT;

    val isDirection: Boolean
        get() = this == UP || this == DOWN || this == LEFT || this == RIGHT
}

data class ButtonEvent(
    val button: PadButton,
    val pressed: Boolean,
    val repeat: Boolean,
    val timeNanos: Long,
)

/**
 * Translates raw Android key and motion events into logical controller buttons.
 * Pure Kotlin (no android.* imports) so the mapping is unit-testable on the JVM.
 *
 * - Every input source (key event, D-pad hat axis, analog stick) keeps its own
 *   bit per button, and a button is "down" while any source holds it. Controllers
 *   that report the same D-pad press as both a key and a hat axis (or a stick
 *   deflection) therefore never fight each other or double-release.
 * - Hat axes, triggers and the left stick use hysteresis so noisy sticks chatter
 *   less and a press cannot flutter across the threshold.
 * - Key repeats are forwarded only for direction buttons; the left stick repeats
 *   through [stickRepeat] driven by the host's frame clock.
 */
class ControllerMapper {
    private val masks = IntArray(PadButton.values().size)
    private var hatX = 0
    private var hatY = 0
    private var stickX = 0
    private var stickY = 0

    fun onKey(
        keyCode: Int,
        pressed: Boolean,
        repeat: Boolean,
        timeMillis: Long,
        out: MutableList<ButtonEvent>,
    ): Boolean {
        val button = mapKey(keyCode) ?: return false
        val t = timeMillis * 1_000_000L
        if (pressed) {
            if (repeat) {
                if (button.isDirection && isDown(button)) {
                    out.add(ButtonEvent(button, true, true, t))
                }
                return true
            }
            setSource(button, SRC_KEY, true, t, out)
        } else {
            setSource(button, SRC_KEY, false, t, out)
        }
        return true
    }

    fun onAxis(axis: Int, value: Float, timeMillis: Long, out: MutableList<ButtonEvent>): Boolean {
        val t = timeMillis * 1_000_000L
        return when (axis) {
            AXIS_HAT_X -> {
                val state = hysteresis(value, hatX, HAT_PRESS, HAT_RELEASE)
                hatX = state
                setSource(PadButton.LEFT, SRC_AXIS, state == -1, t, out)
                setSource(PadButton.RIGHT, SRC_AXIS, state == 1, t, out)
                true
            }
            AXIS_HAT_Y -> {
                val state = hysteresis(value, hatY, HAT_PRESS, HAT_RELEASE)
                hatY = state
                setSource(PadButton.UP, SRC_AXIS, state == -1, t, out)
                setSource(PadButton.DOWN, SRC_AXIS, state == 1, t, out)
                true
            }
            AXIS_BRAKE -> {
                setSource(PadButton.L2, SRC_AXIS, triggerHeld(PadButton.L2, value), t, out)
                true
            }
            AXIS_GAS -> {
                setSource(PadButton.R2, SRC_AXIS, triggerHeld(PadButton.R2, value), t, out)
                true
            }
            AXIS_X -> {
                val state = hysteresis(value, stickX, STICK_PRESS, STICK_RELEASE)
                stickX = state
                setSource(PadButton.LEFT, SRC_STICK, state == -1, t, out)
                setSource(PadButton.RIGHT, SRC_STICK, state == 1, t, out)
                true
            }
            AXIS_Y -> {
                // Android reports stick Y negative when pushed up.
                val state = hysteresis(-value, stickY, STICK_PRESS, STICK_RELEASE)
                stickY = state
                setSource(PadButton.UP, SRC_STICK, state == 1, t, out)
                setSource(PadButton.DOWN, SRC_STICK, state == -1, t, out)
                true
            }
            else -> false
        }
    }

    /** True while the left stick is holding any direction. */
    fun hasStickDirection(): Boolean =
        (masks[PadButton.UP.ordinal] and SRC_STICK) != 0 ||
            (masks[PadButton.DOWN.ordinal] and SRC_STICK) != 0 ||
            (masks[PadButton.LEFT.ordinal] and SRC_STICK) != 0 ||
            (masks[PadButton.RIGHT.ordinal] and SRC_STICK) != 0

    /** Emits a repeat event for each stick-held direction (called by the repeat ticker). */
    fun stickRepeat(timeMillis: Long, out: MutableList<ButtonEvent>): Boolean {
        val t = timeMillis * 1_000_000L
        var any = false
        for (b in STICK_DIRECTIONS) {
            if ((masks[b.ordinal] and SRC_STICK) != 0) {
                out.add(ButtonEvent(b, true, true, t))
                any = true
            }
        }
        return any
    }

    /** Clears held state without emitting releases (used on pause, focus loss, disconnect). */
    fun reset() {
        masks.fill(0)
        hatX = 0
        hatY = 0
        stickX = 0
        stickY = 0
    }

    fun isDown(button: PadButton): Boolean = masks[button.ordinal] != 0

    private fun hysteresis(value: Float, previous: Int, press: Float, release: Float): Int = when {
        value >= press -> 1
        value <= -press -> -1
        kotlin.math.abs(value) <= release -> 0
        else -> previous
    }

    private fun triggerHeld(button: PadButton, value: Float): Boolean {
        val held = (masks[button.ordinal] and SRC_AXIS) != 0
        return when {
            !held && value >= TRIGGER_PRESS -> true
            held && value <= TRIGGER_RELEASE -> false
            else -> held
        }
    }

    private fun setSource(button: PadButton, source: Int, want: Boolean, t: Long, out: MutableList<ButtonEvent>) {
        val idx = button.ordinal
        val wasDown = masks[idx] != 0
        val nextMask = if (want) masks[idx] or source else masks[idx] and source.inv()
        if (nextMask == masks[idx]) return
        masks[idx] = nextMask
        val isNowDown = nextMask != 0
        if (wasDown != isNowDown) {
            out.add(ButtonEvent(button, isNowDown, false, t))
        }
    }

    companion object {
        // Android KeyEvent key codes (kept local so this file stays JVM-testable).
        const val KEY_BUTTON_A = 96
        const val KEY_BUTTON_B = 97
        const val KEY_BUTTON_X = 99
        const val KEY_BUTTON_Y = 100
        const val KEY_DPAD_UP = 19
        const val KEY_DPAD_DOWN = 20
        const val KEY_DPAD_LEFT = 21
        const val KEY_DPAD_RIGHT = 22
        const val KEY_BUTTON_L1 = 102
        const val KEY_BUTTON_R1 = 103
        const val KEY_BUTTON_L2 = 104
        const val KEY_BUTTON_R2 = 105
        const val KEY_BUTTON_START = 108
        const val KEY_BUTTON_SELECT = 109

        // Android MotionEvent axis ids.
        const val AXIS_X = 0
        const val AXIS_Y = 1
        const val AXIS_HAT_X = 15
        const val AXIS_HAT_Y = 16
        const val AXIS_BRAKE = 17
        const val AXIS_GAS = 23

        const val HAT_PRESS = 0.6f
        const val HAT_RELEASE = 0.35f
        const val STICK_PRESS = 0.55f
        const val STICK_RELEASE = 0.30f
        const val TRIGGER_PRESS = 0.55f
        const val TRIGGER_RELEASE = 0.35f

        private const val SRC_KEY = 1
        private const val SRC_AXIS = 2
        private const val SRC_STICK = 4
        private val STICK_DIRECTIONS = arrayOf(PadButton.UP, PadButton.DOWN, PadButton.LEFT, PadButton.RIGHT)

        fun mapKey(keyCode: Int): PadButton? = when (keyCode) {
            KEY_BUTTON_A -> PadButton.A
            KEY_BUTTON_B -> PadButton.B
            KEY_BUTTON_X -> PadButton.X
            KEY_BUTTON_Y -> PadButton.Y
            KEY_DPAD_UP -> PadButton.UP
            KEY_DPAD_DOWN -> PadButton.DOWN
            KEY_DPAD_LEFT -> PadButton.LEFT
            KEY_DPAD_RIGHT -> PadButton.RIGHT
            KEY_BUTTON_L1 -> PadButton.L1
            KEY_BUTTON_R1 -> PadButton.R1
            KEY_BUTTON_L2 -> PadButton.L2
            KEY_BUTTON_R2 -> PadButton.R2
            KEY_BUTTON_START -> PadButton.START
            KEY_BUTTON_SELECT -> PadButton.SELECT
            else -> null
        }
    }
}
