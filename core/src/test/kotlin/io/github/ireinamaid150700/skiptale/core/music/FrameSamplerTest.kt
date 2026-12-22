package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FrameSamplerTest {

    private val layout = LaneLayout(OWNER_LANE_XS, OWNER_LINE_Y)

    @Test
    fun `reads the white dot, the background ring and an even column on a countdown frame`() {
        val frame = countdownFrame().frame()
        val sample = FrameSampler(LaneGeometry(layout, 2376, 1080)).sample(frame)
        for (lane in 0 until 6) {
            assertThat(sample.dotMin(lane)).isEqualTo(245)
            // Vòng gồm 16 điểm, 2 điểm nằm trên vạch mờ, còn lại là nền lửa cam: không xanh.
            assertThat(sample.ringOuter[lane * 3]).isIn(207..212)
            assertThat(sample.blueness(lane, outer = true)).isLessThan(-50)
            assertThat(sample.blueness(lane, outer = false)).isLessThan(-50)
            // Khối trên cùng của cột chỉ có nền lửa cam.
            assertThat((0..2).map { sample.core(lane, 0, it) }).containsExactly(207, 132, 103).inOrder()
        }
    }

    @Test
    fun `the column covers 400 px above the line and 64 px below it, in 58 blocks`() {
        val geometry = LaneGeometry(layout, 2376, 1080)
        assertThat(geometry.columnTop).isEqualTo(507)
        assertThat(geometry.columnBottom).isEqualTo(971)
        assertThat(geometry.columnWidth).isEqualTo(120)
        assertThat(geometry.blockStart(LaneGeometry.PROFILE_BLOCKS)).isEqualTo(464)
    }

    @Test
    fun `a bright block inside the column shows up only in the blocks it covers`() {
        val f = countdownFrame()
        for (y in 507 until 523) for (x in 1062 - 20..1062 + 20) f.set(x, y, 250, 220, 60)
        val sample = FrameSampler(LaneGeometry(layout, 2376, 1080)).sample(f.frame())
        assertThat((0..2).map { sample.core(2, 0, it) }).containsExactly(250, 220, 60).inOrder()
        assertThat((0..2).map { sample.core(2, 3, it) }).containsExactly(207, 132, 103).inOrder()
        assertThat((0..2).map { sample.core(1, 0, it) }).containsExactly(207, 132, 103).inOrder()
    }
}
