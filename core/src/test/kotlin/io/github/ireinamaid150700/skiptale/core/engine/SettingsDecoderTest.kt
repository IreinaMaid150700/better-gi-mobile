package io.github.ireinamaid150700.skiptale.core.engine

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SettingsDecoderTest {
    @Test fun `missing strategy name falls back to first`() {
        assertThat(decodeAutoSkipSettings(null, 0, true).optionStrategy).isEqualTo(OptionStrategy.FIRST)
    }

    @Test fun `unknown strategy name falls back to first`() {
        assertThat(decodeAutoSkipSettings("BOGUS", 0, true).optionStrategy).isEqualTo(OptionStrategy.FIRST)
        assertThat(decodeAutoSkipSettings("last", 0, true).optionStrategy).isEqualTo(OptionStrategy.FIRST)
    }

    @Test fun `known strategy names decode`() {
        assertThat(decodeAutoSkipSettings("LAST", 0, true).optionStrategy).isEqualTo(OptionStrategy.LAST)
        assertThat(decodeAutoSkipSettings("NONE", 0, true).optionStrategy).isEqualTo(OptionStrategy.NONE)
        assertThat(decodeAutoSkipSettings("RANDOM", 0, true).optionStrategy).isEqualTo(OptionStrategy.RANDOM)
    }

    @Test fun `delay below zero is clamped to zero`() {
        assertThat(decodeAutoSkipSettings("FIRST", -1, true).delayBeforeChooseMs).isEqualTo(0L)
        assertThat(decodeAutoSkipSettings("FIRST", Long.MIN_VALUE, true).delayBeforeChooseMs).isEqualTo(0L)
    }

    @Test fun `delay above max is clamped to max`() {
        assertThat(decodeAutoSkipSettings("FIRST", 5_001, true).delayBeforeChooseMs).isEqualTo(5_000L)
        assertThat(decodeAutoSkipSettings("FIRST", Long.MAX_VALUE, true).delayBeforeChooseMs).isEqualTo(5_000L)
    }

    @Test fun `delay inside range is kept`() {
        assertThat(decodeAutoSkipSettings("FIRST", 1_000, true).delayBeforeChooseMs).isEqualTo(1_000L)
    }

    @Test fun `quick skip is kept`() {
        assertThat(decodeAutoSkipSettings("FIRST", 0, false).quickSkip).isFalse()
    }

    @Test fun `clampDelayMs keeps both bounds`() {
        assertThat(clampDelayMs(-5)).isEqualTo(0L)
        assertThat(clampDelayMs(0)).isEqualTo(0L)
        assertThat(clampDelayMs(5_000)).isEqualTo(5_000L)
        assertThat(clampDelayMs(9_999)).isEqualTo(5_000L)
    }

    @Test fun `defaults when nothing is stored`() {
        val defaults = AutoSkipSettings()
        assertThat(decodeAutoSkipSettings(null, defaults.delayBeforeChooseMs, defaults.quickSkip)).isEqualTo(defaults)
    }
}
