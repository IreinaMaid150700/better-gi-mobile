package io.github.ireinamaid150700.skiptale.core.game

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RunConditionsTest {
    private val ok = RunConditions(enabled = true, accessibilityConnected = true, captureActive = true, gameForeground = true)
    @Test fun `all good means act`() { assertThat(ok.blockingStatus()).isNull() }
    @Test fun `disabled wins over everything`() {
        assertThat(RunConditions(false, false, false, false).blockingStatus()).isEqualTo(RunnerStatus.OFF)
    }
    @Test fun `missing accessibility`() { assertThat(ok.copy(accessibilityConnected = false).blockingStatus()).isEqualTo(RunnerStatus.NEED_ACCESSIBILITY) }
    @Test fun `missing capture`() { assertThat(ok.copy(captureActive = false).blockingStatus()).isEqualTo(RunnerStatus.NEED_CAPTURE) }
    @Test fun `game not in foreground`() { assertThat(ok.copy(gameForeground = false).blockingStatus()).isEqualTo(RunnerStatus.PAUSED_NOT_GAME) }
}
