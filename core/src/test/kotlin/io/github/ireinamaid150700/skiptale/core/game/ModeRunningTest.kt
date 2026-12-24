package io.github.ireinamaid150700.skiptale.core.game

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.music.MusicSessionState
import org.junit.Test

class ModeRunningTest {

    @Test fun `auto skip mode follows the switch and ignores the music session`() {
        for (s in MusicSessionState.entries) {
            assertThat(modeRunning(AppMode.AUTO_SKIP, true, s)).isTrue()
            assertThat(modeRunning(AppMode.AUTO_SKIP, false, s)).isFalse()
        }
    }

    @Test fun `music mode runs only while playing and a pause still counts as not running`() {
        assertThat(modeRunning(AppMode.MUSIC, false, MusicSessionState.PLAYING)).isTrue()
        assertThat(modeRunning(AppMode.MUSIC, false, MusicSessionState.PAUSED)).isFalse()
        assertThat(modeRunning(AppMode.MUSIC, false, MusicSessionState.READY)).isFalse()
        assertThat(modeRunning(AppMode.MUSIC, true, MusicSessionState.READY)).isFalse()
    }
}
