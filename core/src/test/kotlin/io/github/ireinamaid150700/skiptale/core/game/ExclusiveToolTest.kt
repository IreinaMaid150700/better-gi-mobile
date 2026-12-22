package io.github.ireinamaid150700.skiptale.core.game

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ExclusiveToolTest {

    @Test
    fun `autoskip runs only when enabled and no tool is active`() {
        assertThat(autoSkipAllowed(enabled = true, tool = ExclusiveTool.NONE)).isTrue()
        assertThat(autoSkipAllowed(enabled = false, tool = ExclusiveTool.NONE)).isFalse()
    }

    @Test
    fun `autoskip does not run while the music measure tool is on, even if enabled`() {
        assertThat(autoSkipAllowed(enabled = true, tool = ExclusiveTool.MUSIC_MEASURE)).isFalse()
    }
}
