package io.github.ireinamaid150700.skiptale.core.game

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ShownStatusTest {
    private val ok = RunConditions(enabled = true, accessibilityConnected = true, captureActive = true, gameForeground = true)

    @Test fun `stale need capture is shown as idle once everything is ready`() {
        assertThat(shownRunnerStatus(ok, RunnerStatus.NEED_CAPTURE)).isEqualTo(RunnerStatus.IDLE)
    }

    @Test fun `disabled is off whatever the runner last wrote`() {
        RunnerStatus.entries.forEach {
            assertThat(shownRunnerStatus(ok.copy(enabled = false), it)).isEqualTo(RunnerStatus.OFF)
        }
    }

    @Test fun `missing condition beats the runner status`() {
        assertThat(shownRunnerStatus(ok.copy(captureActive = false), RunnerStatus.IN_TALK)).isEqualTo(RunnerStatus.NEED_CAPTURE)
        assertThat(shownRunnerStatus(ok.copy(gameForeground = false), RunnerStatus.IN_TALK)).isEqualTo(RunnerStatus.PAUSED_NOT_GAME)
    }

    @Test fun `dialogue states pass through`() {
        assertThat(shownRunnerStatus(ok, RunnerStatus.IN_TALK)).isEqualTo(RunnerStatus.IN_TALK)
        assertThat(shownRunnerStatus(ok, RunnerStatus.WAITING_USER_OPTION)).isEqualTo(RunnerStatus.WAITING_USER_OPTION)
        assertThat(shownRunnerStatus(ok, RunnerStatus.IDLE)).isEqualTo(RunnerStatus.IDLE)
    }
}
