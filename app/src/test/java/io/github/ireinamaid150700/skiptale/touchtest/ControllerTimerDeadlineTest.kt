package io.github.ireinamaid150700.skiptale.touchtest

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ControllerTimerDeadlineTest {
    private val ns = 1_000_000L

    /** Giờ thật (ns) lúc hẹn giờ chạy sớm nhất: khi `uptimeMillis()` vừa tới mốc. */
    private fun earliestRunNanos(deadlineMs: Long) = deadlineMs * ns

    @Test fun `the timer never runs before the delay even when the clock read was almost a millisecond behind`() {
        for (fractionNanos in listOf(0L, 1L, 400_000L, 999_999L)) {
            for (delayNanos in listOf(1L, 999_999L, 1_000_000L, 20_000_000L, 20_300_000L, 29_999_999L)) {
                val realNanos = 1_000 * ns + fractionNanos
                val deadline = TouchTestRun.timerDeadlineUptimeMs(realNanos / ns, delayNanos)
                assertThat(earliestRunNanos(deadline) - realNanos).isAtLeast(delayNanos)
            }
        }
    }

    @Test fun `the timer runs at most two milliseconds late`() {
        val realNanos = 1_000 * ns
        assertThat(TouchTestRun.timerDeadlineUptimeMs(1_000, 20 * ns)).isEqualTo(1_021)
        assertThat(earliestRunNanos(TouchTestRun.timerDeadlineUptimeMs(1_000, 20 * ns + 1)) - realNanos).isAtMost(20 * ns + 2 * ns)
    }
}
