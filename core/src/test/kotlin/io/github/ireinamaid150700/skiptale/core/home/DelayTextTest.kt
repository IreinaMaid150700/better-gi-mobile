package io.github.ireinamaid150700.skiptale.core.home

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class DelayTextTest {
    @Test fun `tenth of a second uses comma`() = assertThat(delaySecondsText(100)).isEqualTo("0,1")
    @Test fun `one and a half seconds`() = assertThat(delaySecondsText(1500)).isEqualTo("1,5")
    @Test fun `whole seconds have no decimal`() = assertThat(delaySecondsText(5000)).isEqualTo("5")
}
