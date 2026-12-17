package com.beatbox.app

import com.beatbox.app.input.ButtonEvent
import com.beatbox.app.input.ControllerMapper
import com.beatbox.app.input.PadButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ControllerMapperTest {
    private val out = ArrayList<ButtonEvent>()

    private fun press(m: ControllerMapper, key: Int, repeat: Boolean = false, t: Long = 1000) =
        m.onKey(key, pressed = true, repeat = repeat, timeMillis = t, out = out)

    private fun release(m: ControllerMapper, key: Int, t: Long = 1100) =
        m.onKey(key, pressed = false, repeat = false, timeMillis = t, out = out)

    @Test fun aPressProducesOneDownAndOneUpAndIgnoresRepeat() {
        val m = ControllerMapper()
        assertTrue(press(m, ControllerMapper.KEY_BUTTON_A))
        press(m, ControllerMapper.KEY_BUTTON_A, repeat = true)
        release(m, ControllerMapper.KEY_BUTTON_A)
        assertEquals(2, out.size)
        assertEquals(PadButton.A, out[0].button)
        assertTrue(out[0].pressed)
        assertFalse(out[0].repeat)
        assertEquals(1_000_000_000L, out[0].timeNanos)
        assertEquals(PadButton.A, out[1].button)
        assertFalse(out[1].pressed)
    }

    @Test fun duplicateKeyDownIsDeduplicated() {
        val m = ControllerMapper()
        press(m, ControllerMapper.KEY_BUTTON_A)
        press(m, ControllerMapper.KEY_BUTTON_A)
        assertEquals(1, out.size)
        release(m, ControllerMapper.KEY_BUTTON_A)
        assertEquals(2, out.size)
        assertEquals(PadButton.A, out[0].button)
        assertTrue(out[0].pressed)
        assertEquals(PadButton.A, out[1].button)
        assertFalse(out[1].pressed)
    }

    @Test fun directionRepeatIsForwardedOnlyWhileHeld() {
        val m = ControllerMapper()
        press(m, ControllerMapper.KEY_DPAD_RIGHT)
        press(m, ControllerMapper.KEY_DPAD_RIGHT, repeat = true)
        press(m, ControllerMapper.KEY_DPAD_RIGHT, repeat = true)
        release(m, ControllerMapper.KEY_DPAD_RIGHT)
        assertEquals(4, out.size)
        assertTrue(out[1].repeat)
        assertTrue(out[2].repeat)
        assertEquals(PadButton.RIGHT, out[1].button)
    }

    @Test fun repeatForNonDirectionIsSuppressed() {
        val m = ControllerMapper()
        press(m, ControllerMapper.KEY_BUTTON_START)
        press(m, ControllerMapper.KEY_BUTTON_START, repeat = true)
        assertEquals(1, out.size)
    }

    @Test fun unknownKeysAreNotConsumed() {
        val m = ControllerMapper()
        assertFalse(press(m, 4 /* KEYCODE_BACK */))
        assertTrue(out.isEmpty())
    }

    @Test fun hatAxisMovesWithHysteresis() {
        val m = ControllerMapper()
        assertTrue(m.onAxis(ControllerMapper.AXIS_HAT_X, 1.0f, 10, out))
        assertEquals(1, out.size)
        assertEquals(PadButton.RIGHT, out[0].button)
        assertTrue(out[0].pressed)

        // Inside the hysteresis band nothing changes.
        m.onAxis(ControllerMapper.AXIS_HAT_X, 0.5f, 11, out)
        m.onAxis(ControllerMapper.AXIS_HAT_X, 0.45f, 12, out)
        assertEquals(1, out.size)

        // Leaving the band releases.
        m.onAxis(ControllerMapper.AXIS_HAT_X, 0.2f, 13, out)
        assertEquals(2, out.size)
        assertFalse(out[1].pressed)
        assertEquals(PadButton.RIGHT, out[1].button)
    }

    @Test fun hatAxisDirectFlipPressesOpposite() {
        val m = ControllerMapper()
        m.onAxis(ControllerMapper.AXIS_HAT_X, -1.0f, 10, out)
        m.onAxis(ControllerMapper.AXIS_HAT_Y, -1.0f, 11, out)
        m.onAxis(ControllerMapper.AXIS_HAT_X, 1.0f, 12, out)
        val buttons = out.map { it.button to it.pressed }
        assertTrue(buttons.contains(PadButton.LEFT to true))
        assertTrue(buttons.contains(PadButton.UP to true))
        assertTrue(buttons.contains(PadButton.LEFT to false))
        assertTrue(buttons.contains(PadButton.RIGHT to true))
    }

    @Test fun analogTriggerUsesHysteresis() {
        val m = ControllerMapper()
        m.onAxis(ControllerMapper.AXIS_BRAKE, 0.5f, 10, out)
        assertEquals(0, out.size)
        m.onAxis(ControllerMapper.AXIS_BRAKE, 0.6f, 11, out)
        assertEquals(1, out.size)
        assertEquals(PadButton.L2, out[0].button)
        m.onAxis(ControllerMapper.AXIS_BRAKE, 0.4f, 12, out)
        assertEquals(1, out.size)
        m.onAxis(ControllerMapper.AXIS_BRAKE, 0.3f, 13, out)
        assertEquals(2, out.size)
        assertFalse(out[1].pressed)
    }

    @Test fun digitalL2AndAnalogL2ShareOneState() {
        val m = ControllerMapper()
        press(m, ControllerMapper.KEY_BUTTON_L2)
        m.onAxis(ControllerMapper.AXIS_BRAKE, 1.0f, 1001, out)
        release(m, ControllerMapper.KEY_BUTTON_L2)
        m.onAxis(ControllerMapper.AXIS_BRAKE, 0.0f, 1002, out)
        assertEquals(2, out.size)
        assertEquals(PadButton.L2, out[0].button)
        assertTrue(out[0].pressed)
        assertFalse(out[1].pressed)
    }

    @Test fun leftStickEmitsDirectionsWithHysteresisAndRepeat() {
        val m = ControllerMapper()
        m.onAxis(ControllerMapper.AXIS_X, 0.4f, 10, out) // below press threshold
        assertTrue(out.isEmpty())
        m.onAxis(ControllerMapper.AXIS_X, 0.8f, 11, out) // push right
        assertEquals(1, out.size)
        assertEquals(PadButton.RIGHT, out[0].button)
        assertTrue(out[0].pressed)
        assertTrue(m.hasStickDirection())
        m.onAxis(ControllerMapper.AXIS_X, 0.5f, 12, out) // inside hysteresis band: stays held
        assertEquals(1, out.size)
        assertTrue(m.hasStickDirection())
        out.clear()
        assertTrue(m.stickRepeat(13, out))
        assertEquals(PadButton.RIGHT, out[0].button)
        assertTrue(out[0].repeat)
        out.clear()
        m.onAxis(ControllerMapper.AXIS_X, 0.1f, 14, out) // release
        assertEquals(1, out.size)
        assertFalse(out[0].pressed)
        assertFalse(m.hasStickDirection())
    }

    @Test fun leftStickVerticalIsInverted() {
        val m = ControllerMapper()
        m.onAxis(ControllerMapper.AXIS_Y, -0.9f, 10, out) // stick up
        assertEquals(1, out.size)
        assertEquals(PadButton.UP, out[0].button)
        assertTrue(out[0].pressed)
        m.onAxis(ControllerMapper.AXIS_Y, 0.0f, 11, out)
        assertEquals(2, out.size)
        assertFalse(out[1].pressed)
        m.onAxis(ControllerMapper.AXIS_Y, 0.95f, 12, out) // stick down
        assertEquals(PadButton.DOWN, out[2].button)
        assertTrue(out[2].pressed)
    }

    @Test fun keyAndHatSourcesReleaseIndependently() {
        val m = ControllerMapper()
        press(m, ControllerMapper.KEY_DPAD_UP)
        m.onAxis(ControllerMapper.AXIS_HAT_Y, -1.0f, 1001, out) // same direction from hat axis: no duplicate
        assertEquals(1, out.size)
        release(m, ControllerMapper.KEY_DPAD_UP) // key released but hat still holds it
        assertEquals(1, out.size)
        assertTrue(m.isDown(PadButton.UP))
        m.onAxis(ControllerMapper.AXIS_HAT_Y, 0.0f, 1002, out) // final release emits once
        assertEquals(2, out.size)
        assertFalse(out[1].pressed)
        assertEquals(PadButton.UP, out[1].button)
    }

    @Test fun stickAndDpadCanBeHeldTogether() {
        val m = ControllerMapper()
        press(m, ControllerMapper.KEY_DPAD_LEFT)
        m.onAxis(ControllerMapper.AXIS_X, 0.9f, 1001, out) // stick right while dpad left
        assertTrue(m.isDown(PadButton.LEFT))
        assertTrue(m.isDown(PadButton.RIGHT))
        release(m, ControllerMapper.KEY_DPAD_LEFT)
        assertFalse(m.isDown(PadButton.LEFT))
        assertTrue(m.isDown(PadButton.RIGHT))
    }

    @Test fun resetClearsHeldStateSilently() {
        val m = ControllerMapper()
        press(m, ControllerMapper.KEY_BUTTON_A)
        out.clear()
        m.reset()
        assertFalse(m.isDown(PadButton.A))
        // After reset, a fresh press is reported again.
        press(m, ControllerMapper.KEY_BUTTON_A)
        assertEquals(1, out.size)
    }
}
