package io.github.ireinamaid150700.skiptale.core.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class AutoSkipSettingsTest {
    @Test fun `defaults match spec`() {
        assertThat(AutoSkipSettings()).isEqualTo(AutoSkipSettings(OptionStrategy.FIRST, 0, true))
    }

    @Test fun `option strategies are first last random none`() {
        assertThat(OptionStrategy.entries.map { it.name }).containsExactly("FIRST", "LAST", "RANDOM", "NONE").inOrder()
    }

    @Test fun `random strategy keeps the other settings`() {
        assertThat(AutoSkipSettings(OptionStrategy.RANDOM, 1_000, false))
            .isEqualTo(AutoSkipSettings().copy(optionStrategy = OptionStrategy.RANDOM, delayBeforeChooseMs = 1_000, quickSkip = false))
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
