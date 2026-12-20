package io.github.ireinamaid150700.skiptale.core.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class AutoSkipSettingsTest {
    @Test fun `defaults match spec`() {
        assertThat(AutoSkipSettings()).isEqualTo(AutoSkipSettings(OptionStrategy.FIRST, 0, true))
    }

    @Test fun `tua only forces none`() {
        assertThat(AutoSkipSettings(OptionStrategy.LAST).withTuaOnly(true).optionStrategy).isEqualTo(OptionStrategy.NONE)
    }

    @Test fun `tua only off keeps strategy`() {
        assertThat(AutoSkipSettings(OptionStrategy.LAST).withTuaOnly(false).optionStrategy).isEqualTo(OptionStrategy.LAST)
    }

    @Test fun `delay accepts both bounds`() {
        assertThat(AutoSkipSettings(delayBeforeChooseMs = 0).delayBeforeChooseMs).isEqualTo(0L)
        assertThat(AutoSkipSettings(delayBeforeChooseMs = AutoSkipSettings.MAX_DELAY_MS).delayBeforeChooseMs)
            .isEqualTo(5_000L)
    }

    @Test fun `delay below zero is rejected`() {
        assertThrows(IllegalArgumentException::class.java) { AutoSkipSettings(delayBeforeChooseMs = -1) }
    }

    @Test fun `delay above max is rejected`() {
        assertThrows(IllegalArgumentException::class.java) {
            AutoSkipSettings(delayBeforeChooseMs = AutoSkipSettings.MAX_DELAY_MS + 1)
        }
    }
}
