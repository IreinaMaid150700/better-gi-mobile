package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HandTouchTest {
    private val clean = touch(TouchTestPart.TAPS, 0, 0, TouchAction.DOWN, 0, 1)

    @Test fun `accessibility event is not hand touch`() {
        assertThat(isHandTouch(clean, true)).isFalse()
        assertThat(isHandTouch(clean, false)).isFalse()
    }

    @Test fun `finger tool type is hand touch`() {
        assertThat(isHandTouch(clean.copy(toolType = TOOL_TYPE_FINGER), true)).isTrue()
        assertThat(isHandTouch(clean.copy(toolType = TOOL_TYPE_FINGER), false)).isTrue()
    }

    @Test fun `other device id is hand touch`() {
        assertThat(isHandTouch(clean.copy(deviceId = 5), false)).isTrue()
    }

    @Test fun `missing accessibility flag is hand touch only when supported`() {
        assertThat(isHandTouch(clean.copy(flags = 0), true)).isTrue()
        assertThat(isHandTouch(clean.copy(flags = 0), false)).isFalse()
        assertThat(isHandTouch(clean.copy(flags = FLAG_IS_ACCESSIBILITY_EVENT or 0x1), true)).isFalse()
    }

    @Test fun `cancel is never a hand touch`() {
        val cancel = clean.copy(action = TouchAction.CANCEL, deviceId = 7, toolType = TOOL_TYPE_FINGER, flags = 0)
        assertThat(isHandTouch(cancel, true)).isFalse()
        assertThat(isHandTouch(cancel.copy(action = TouchAction.MOVE), true)).isTrue()
        assertThat(isHandTouch(cancel.copy(action = TouchAction.UP), true)).isTrue()
    }
}
