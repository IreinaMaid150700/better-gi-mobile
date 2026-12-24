package io.github.ireinamaid150700.skiptale.music

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.geometry.ScreenBox
import io.github.ireinamaid150700.skiptale.core.music.play.OffsetLevels
import io.github.ireinamaid150700.skiptale.core.touch.LanePoint
import org.junit.Test

class PlayRunTest {

    private val lanes = (0 until 6).map { LanePoint(400f + it * 300f, 900f) }

    @Test
    fun `lanes whose touch point is inside the bubble are blocked`() {
        // Nút nổi 120 px trùm điểm chạm của làn 5 (1900, 900).
        assertThat(PlayRun.blockedLanes(lanes, ScreenBox(1850, 850, 1970, 970))).containsExactly(5)
        assertThat(PlayRun.blockedLanes(lanes, ScreenBox(0, 0, 120, 120))).isEmpty()
        assertThat(PlayRun.blockedLanes(lanes, null)).isEmpty()
    }

    @Test
    fun `frame timestamps on the same clock are not shifted`() {
        assertThat(PlayRun.clockShiftFor(frameNanos = 5_000_000_000, receivedNanos = 5_030_000_000)).isEqualTo(0)
    }

    @Test
    fun `frame timestamps on another clock are moved to the time they arrived`() {
        assertThat(PlayRun.clockShiftFor(frameNanos = 1_000_000, receivedNanos = 9_000_000_000)).isEqualTo(8_999_000_000)
    }

    private fun setup(level: Int, breakTest: Boolean = false) = PlaySetup(true, breakTest, level) { level }

    @Test
    fun `a complete test play moves to the next level and a stopped one stays`() {
        assertThat(testLevelsAfter(OffsetLevels(0), setup(0), complete = true)).isEqualTo(OffsetLevels(-30, 0))
        assertThat(testLevelsAfter(OffsetLevels(0), setup(0), complete = false)).isEqualTo(OffsetLevels(0, 0))
    }

    @Test
    fun `a break test play keeps the level`() {
        assertThat(testLevelsAfter(OffsetLevels(-30, 0), setup(-30, breakTest = true), complete = true))
            .isEqualTo(OffsetLevels(-30, -30))
    }

    @Test
    fun `a level picked during the play is kept`() {
        assertThat(testLevelsAfter(OffsetLevels(45, 0), setup(30), complete = true)).isEqualTo(OffsetLevels(45, 30))
    }
}
