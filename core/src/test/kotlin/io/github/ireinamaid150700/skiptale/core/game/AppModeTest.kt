package io.github.ireinamaid150700.skiptale.core.game

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AppModeTest {

    @Test fun `a missing or unknown saved mode is auto skip`() {
        assertThat(decodeAppMode(null)).isEqualTo(AppMode.AUTO_SKIP)
        assertThat(decodeAppMode("ALBUM")).isEqualTo(AppMode.AUTO_SKIP)
        assertThat(decodeAppMode("MUSIC")).isEqualTo(AppMode.MUSIC)
    }

    @Test fun `a diagnostics tool owns the bubble whatever the mode`() {
        for (mode in AppMode.entries) {
            assertThat(bubbleOwner(mode, ExclusiveTool.MUSIC_MEASURE)).isEqualTo(BubbleOwner.MUSIC_MEASURE)
            assertThat(bubbleOwner(mode, ExclusiveTool.MUSIC_PLAY_TEST)).isEqualTo(BubbleOwner.MUSIC_PLAY)
        }
    }

    @Test fun `without a tool the mode owns the bubble`() {
        assertThat(bubbleOwner(AppMode.AUTO_SKIP, ExclusiveTool.NONE)).isEqualTo(BubbleOwner.AUTO_SKIP)
        assertThat(bubbleOwner(AppMode.MUSIC, ExclusiveTool.NONE)).isEqualTo(BubbleOwner.MUSIC_PLAY)
    }
}
