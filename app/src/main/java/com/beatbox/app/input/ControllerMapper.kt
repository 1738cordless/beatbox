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
 * Translates raw Android key and axis events into logical controller buttons.
 * Pure Kotlin (no android.* imports) so the mapping is unit-testable on the JVM.
 *
 * - Buttons the OS reports twice (key + hat axes, or key + analog trigger) are
 *   deduplicated through one shared pressed-state table.
 * - Key repeats are forwarded only for direction buttons; everything else is
 *   press-once.
 * - Analog triggers and hat axes use hysteresis so noisy sticks cannot chatter.
 */
class ControllerMapper {
    private val down = BooleanArray(PadButton.values().size)
    private var hatX = 0
    private var hatY = 0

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
                if (button.isDirection && down[button.ordinal]) {
                    out.add(ButtonEvent(button, true, true, t))
                }
                return true
            }
            setDown(button, true, false, t, out)
        } else {
            setDown(button, false, false, t, out)
        }
        return true
    }

    fun onAxis(axis: Int, value: Float, timeMillis: Long, out: MutableList<ButtonEvent>): Boolean {
        val t = timeMillis * 1_000_000L
        return when (axis) {
            AXIS_HAT_X -> {
                val state = when {
                    value >= HAT_PRESS -> 1
                    value <= -HAT_PRESS -> -1
                    kotlin.math.abs(value) <= HAT_RELEASE -> 0
                    else -> hatX // inside hysteresis band: keep previous
                }
                hatX = state
                setDown(PadButton.LEFT, state == -1, false, t, out)
                setDown(PadButton.RIGHT, state == 1, false, t, out)
                true
            }
            AXIS_HAT_Y -> {
                val state = when {
                    value >= HAT_PRESS -> 1
                    value <= -HAT_PRESS -> -1
                    kotlin.math.abs(value) <= HAT_RELEASE -> 0
                    else -> hatY
                }
                hatY = state
                setDown(PadButton.UP, state == -1, false, t, out)
                setDown(PadButton.DOWN, state == 1, false, t, out)
                true
            }
            AXIS_BRAKE -> {
                triggerAxis(PadButton.L2, value, t, out)
                true
            }
            AXIS_GAS -> {
                triggerAxis(PadButton.R2, value, t, out)
                true
            }
            else -> false
        }
    }

    /** Clears held state without emitting releases (used on pause, focus loss, disconnect). */
    fun reset() {
        down.fill(false)
        hatX = 0
        hatY = 0
    }

    fun isDown(button: PadButton): Boolean = down[button.ordinal]

    private fun triggerAxis(button: PadButton, value: Float, t: Long, out: MutableList<ButtonEvent>) {
        val isDown = down[button.ordinal]
        if (!isDown && value >= TRIGGER_PRESS) {
            setDown(button, true, false, t, out)
        } else if (isDown && value <= TRIGGER_RELEASE) {
            setDown(button, false, false, t, out)
        }
    }

    private fun setDown(button: PadButton, pressed: Boolean, repeat: Boolean, t: Long, out: MutableList<ButtonEvent>) {
        val idx = button.ordinal
        if (down[idx] == pressed) return
        down[idx] = pressed
        out.add(ButtonEvent(button, pressed, repeat, t))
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
        const val AXIS_HAT_X = 15
        const val AXIS_HAT_Y = 16
        const val AXIS_BRAKE = 17
        const val AXIS_GAS = 23

        const val HAT_PRESS = 0.6f
        const val HAT_RELEASE = 0.35f
        const val TRIGGER_PRESS = 0.55f
        const val TRIGGER_RELEASE = 0.35f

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
