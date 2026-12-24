package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MusicPlayStateTest {

    @Test fun `without screen capture the shown state is need capture even before a start`() {
        for (session in MusicSessionState.entries) {
            assertThat(shownMusicState(captureActive = false, session)).isEqualTo(MusicShownState.NEED_CAPTURE)
        }
    }

    @Test fun `with screen capture the shown state follows the session`() {
        assertThat(shownMusicState(true, MusicSessionState.READY)).isEqualTo(MusicShownState.READY)
        assertThat(shownMusicState(true, MusicSessionState.PLAYING)).isEqualTo(MusicShownState.PLAYING)
        assertThat(shownMusicState(true, MusicSessionState.PAUSED)).isEqualTo(MusicShownState.PAUSED)
    }

    @Test fun `the offset is clamped to minus and plus 500 ms and rounded to the nearest 10 ms`() {
        assertThat(clampMusicOffsetMs(0)).isEqualTo(0)
        assertThat(clampMusicOffsetMs(34)).isEqualTo(30)
        assertThat(clampMusicOffsetMs(35)).isEqualTo(40)
        assertThat(clampMusicOffsetMs(-34)).isEqualTo(-30)
        assertThat(clampMusicOffsetMs(-36)).isEqualTo(-40)
        assertThat(clampMusicOffsetMs(501)).isEqualTo(500)
        assertThat(clampMusicOffsetMs(-9999)).isEqualTo(-500)
        assertThat(MUSIC_DEFAULT_OFFSET_MS).isEqualTo(0)
    }
}
