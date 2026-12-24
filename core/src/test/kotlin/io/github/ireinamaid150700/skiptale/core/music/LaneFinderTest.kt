package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LaneFinderTest {

    private fun assertLanes(result: LaneSearch, xs: List<Int>, y: Int) {
        assertThat(result).isInstanceOf(LaneSearch.Found::class.java)
        val layout = (result as LaneSearch.Found).layout
        assertThat(layout.xs).hasSize(xs.size)
        layout.xs.zip(xs).forEach { (got, want) -> assertThat(got).isIn(want - 3..want + 3) }
        assertThat(layout.y).isIn(y - 3..y + 3)
    }

    private fun assertMiss(result: LaneSearch, miss: LaneMiss) {
        assertThat(result).isEqualTo(LaneSearch.NotFound(miss))
    }

    @Test
    fun `finds six evenly spaced dots on the line of a countdown frame`() {
        assertLanes(findLanes(countdownFrame().frame()), OWNER_LANE_XS, OWNER_LINE_Y)
    }

    @Test
    fun `finds the lanes when the whole row is shifted a little but still centred`() {
        val xs = OWNER_LANE_XS.map { it + 40 }
        assertLanes(findLanes(countdownFrame(xs, ys = List(6) { 880 }).frame()), xs, 880)
    }

    @Test
    fun `refuses a row of six even dots that is far off the middle of the screen`() {
        assertMiss(findLanes(countdownFrame(OWNER_LANE_XS.map { it - 300 }).frame()), LaneMiss.NOT_CENTERED)
    }

    @Test
    fun `refuses a frame with only five dots`() {
        assertMiss(findLanes(countdownFrame(OWNER_LANE_XS.drop(1)).frame()), LaneMiss.NOT_ENOUGH_DOTS)
    }

    @Test
    fun `refuses six dots that are not evenly spaced`() {
        val xs = listOf(564, 813, 1062, 1330, 1561, 1810)
        assertMiss(findLanes(countdownFrame(xs).frame()), LaneMiss.NOT_EVEN)
    }

    @Test
    fun `refuses the arc layout where the dots are not on one row`() {
        val xs = listOf(600, 830, 1060, 1316, 1546, 1776)
        val ys = listOf(780, 860, 900, 900, 860, 780)
        assertThat(findLanes(countdownFrame(xs, ys).frame())).isInstanceOf(LaneSearch.NotFound::class.java)
    }

    @Test
    fun `refuses a frame without any dots`() {
        assertMiss(findLanes(countdownFrame(emptyList()).frame()), LaneMiss.NOT_ENOUGH_DOTS)
    }

    /**
     * Ảnh chủ chụp lúc đếm ngược (đã bị thu nhỏ còn 1280x582). Chỉ giữ dải quanh 6 làn, phần còn lại và góc UID tô đen.
     * Tâm chấm đo bằng mắt trên ảnh: x ≈ 304, 438, 572, 707, 841, 976; y ≈ 489.
     */
    @Test
    fun `finds the lanes on the band cut from the owner's countdown screenshot`() {
        val frame = javaClass.getResourceAsStream("/music/countdown-owner-1280x582-lanes.png")!!
            .let { SyntheticFrame.fromPng(it) }
            .frame()
        assertLanes(findLanes(frame), listOf(304, 438, 572, 707, 841, 976), 489)
    }
}
