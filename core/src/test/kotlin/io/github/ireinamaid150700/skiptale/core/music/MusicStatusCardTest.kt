package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.home.AccessibilityState
import org.junit.Test

class MusicStatusCardTest {

    private fun card(a: AccessibilityState, capture: Boolean, s: MusicSessionState) = musicStatusCard(a, capture, s)

    @Test fun `accessibility off or not responding is row 1 whatever else is true`() {
        for (a in listOf(AccessibilityState.OFF, AccessibilityState.NOT_RESPONDING)) {
            for (capture in listOf(false, true)) {
                for (s in MusicSessionState.entries) {
                    assertThat(card(a, capture, s)).isEqualTo(MusicStatusCard.NEED_ACCESSIBILITY)
                }
            }
        }
    }

    @Test fun `missing capture is row 2 even when a session is playing`() {
        for (s in MusicSessionState.entries) {
            assertThat(card(AccessibilityState.CONNECTED, false, s)).isEqualTo(MusicStatusCard.NEED_CAPTURE)
        }
    }

    @Test fun `ready paused and playing are rows 3 4 and 5`() {
        assertThat(card(AccessibilityState.CONNECTED, true, MusicSessionState.READY)).isEqualTo(MusicStatusCard.READY)
        assertThat(card(AccessibilityState.CONNECTED, true, MusicSessionState.PAUSED)).isEqualTo(MusicStatusCard.PAUSED)
        assertThat(card(AccessibilityState.CONNECTED, true, MusicSessionState.PLAYING)).isEqualTo(MusicStatusCard.PLAYING)
    }

    @Test fun `connecting accessibility is not yet an error`() {
        assertThat(card(AccessibilityState.CONNECTING, true, MusicSessionState.READY)).isEqualTo(MusicStatusCard.READY)
    }

    @Test fun `all five rows are reachable`() {
        val rows = AccessibilityState.entries.flatMap { a ->
            listOf(false, true).flatMap { c -> MusicSessionState.entries.map { card(a, c, it) } }
        }.toSet()
        assertThat(rows).isEqualTo(MusicStatusCard.entries.toSet())
    }
}
