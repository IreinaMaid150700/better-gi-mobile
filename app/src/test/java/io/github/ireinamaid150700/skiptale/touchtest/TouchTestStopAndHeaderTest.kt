package io.github.ireinamaid150700.skiptale.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import io.github.ireinamaid150700.skiptale.core.touchtest.InvalidReason
import io.github.ireinamaid150700.skiptale.core.touchtest.Scenario
import io.github.ireinamaid150700.skiptale.core.touchtest.TouchTestPart
import org.junit.Test

class TouchTestStopAndHeaderTest {

    @Test fun `pause while the screen is being recreated is recorded as recreated, not background`() {
        assertThat(pauseReason(recreating = true, inCall = false, screenOff = false)).isEqualTo(InvalidReason.RECREATED)
        assertThat(pauseReason(recreating = true, inCall = true, screenOff = true)).isEqualTo(InvalidReason.RECREATED)
    }

    @Test fun `pause reasons without recreation`() {
        assertThat(pauseReason(recreating = false, inCall = true, screenOff = true)).isEqualTo(InvalidReason.INCOMING_CALL)
        assertThat(pauseReason(recreating = false, inCall = false, screenOff = true)).isEqualTo(InvalidReason.SCREEN_OFF)
        assertThat(pauseReason(recreating = false, inCall = false, screenOff = false)).isEqualTo(InvalidReason.BACKGROUND)
    }

    @Test fun `losing focus is recorded as focus lost, or recreated, a call, or screen off`() {
        assertThat(focusLossReason(recreating = false, inCall = false, screenOff = false)).isEqualTo(InvalidReason.FOCUS_LOST)
        assertThat(focusLossReason(recreating = false, inCall = true, screenOff = false)).isEqualTo(InvalidReason.INCOMING_CALL)
        assertThat(focusLossReason(recreating = true, inCall = false, screenOff = false)).isEqualTo(InvalidReason.RECREATED)
        assertThat(focusLossReason(recreating = false, inCall = false, screenOff = true)).isEqualTo(InvalidReason.SCREEN_OFF)
    }

    @Test fun `focus loss order is recreated, then call, then screen off`() {
        assertThat(focusLossReason(recreating = true, inCall = true, screenOff = true)).isEqualTo(InvalidReason.RECREATED)
        assertThat(focusLossReason(recreating = false, inCall = true, screenOff = true)).isEqualTo(InvalidReason.INCOMING_CALL)
    }

    @Test fun `ColorOS version is read from getprop output, missing keys are empty`() {
        val output = """
            [ro.build.version.release]: [14]
            [ro.build.version.oplusrom]: [V14.0.0]
            [ro.product.brand]: [OPPO]
        """.trimIndent()
        assertThat(parseGetprop(output, COLOR_OS_PROPS)).containsExactly(
            "ro.build.version.opporom", "",
            "ro.build.version.oplusrom", "V14.0.0",
            "ro.build.version.oplusrom.display", "",
        ).inOrder()
        assertThat(parseGetprop("", listOf("ro.build.version.opporom"))).containsExactly("ro.build.version.opporom", "")
    }

    @Test fun `the middle refresh sample is half of the planned run, tails included`() {
        val taps = Scenario(TouchTestPart.TAPS, 1, listOf(LaneChange(0, 0, true), LaneChange(239_000, 0, false)))
        val random = Scenario(TouchTestPart.RANDOM, 2, listOf(LaneChange(0, 1, true), LaneChange(599_000, 1, false)))
        // (239 000 + 1 000) + (599 000 + 1 000)
        assertThat(TouchTestRun.plannedDurationMs(listOf(taps, random))).isEqualTo(840_000L)
        assertThat(TouchTestRun.plannedDurationMs(emptyList())).isEqualTo(0L)
    }
}
