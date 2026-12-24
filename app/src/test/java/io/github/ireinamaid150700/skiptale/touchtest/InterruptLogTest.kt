package io.github.ireinamaid150700.skiptale.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touchtest.InvalidReason
import org.junit.Test

class InterruptLogTest {
    private val written = mutableListOf<InvalidReason>()
    private val log = InterruptLog { written += it }

    @Test fun `many stops in one run write the interrupted line once, with the first reason`() {
        log.newRun()
        log.interrupted(InvalidReason.HAND_TOUCH)
        log.interrupted(InvalidReason.HAND_TOUCH)
        log.interrupted(InvalidReason.USER_STOPPED)
        assertThat(written).containsExactly(InvalidReason.HAND_TOUCH)
    }

    @Test fun `a new run writes its own interrupted line`() {
        log.newRun()
        log.interrupted(InvalidReason.SCREEN_OFF)
        log.newRun()
        log.interrupted(InvalidReason.BACKGROUND)
        log.interrupted(InvalidReason.FOCUS_LOST)
        assertThat(written).containsExactly(InvalidReason.SCREEN_OFF, InvalidReason.BACKGROUND).inOrder()
    }
}
