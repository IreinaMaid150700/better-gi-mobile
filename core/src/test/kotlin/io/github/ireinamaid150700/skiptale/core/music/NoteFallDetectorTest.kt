package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Khung tổng hợp cỡ nửa màn của chủ (1188x540): cột làn 0 từ y 253, nửa trên cột tới y 369. */
class NoteFallDetectorTest {

    private val xs = OWNER_LANE_XS.map { it / 2 }
    private val y = OWNER_LINE_Y / 2
    private val sampler = FrameSampler(LaneGeometry(LaneLayout(xs, y), 1188, 540))

    private fun countdown() = countdownFrame(xs, List(6) { y }, width = 1188, height = 540, radius = 10)

    /** Một hình chữ nhật màu ([r], [g], [b]) ở cột làn 0, từ [top] cao [height] px. */
    private fun block(top: Int, height: Int = 40, r: Int = 250, g: Int = 220, b: Int = 60): SyntheticFrame {
        val f = countdown()
        for (yy in top until top + height) for (x in xs[0] - 25..xs[0] + 25) f.set(x, yy, r, g, b)
        return f
    }

    /** Đưa [frames] cho bộ nhận, cách nhau [stepMs]; trả số thứ tự (từ 0) của khung đầu tiên báo nốt rơi, hoặc `null`. */
    private fun firstFalling(frames: List<SyntheticFrame>, stepMs: Double = 1_000.0 / 60): Int? {
        val detector = NoteFallDetector(lanes = 6, noteDelta = 60f, stepsNeeded = 3)
        frames.forEachIndexed { i, f ->
            if (detector.offer(sampler.sample(f.frame((i * stepMs * 1_000_000).toLong())))) return i
        }
        return null
    }

    @Test fun `a note falling at 0,4 px per ms is found after three steps`() {
        assertThat(firstFalling(List(12) { block(top = 230 + 7 * it) })).isEqualTo(4)
    }

    @Test fun `a note falling at 30 frames per second is found too`() {
        assertThat(firstFalling(List(8) { block(top = 230 + 13 * it) }, stepMs = 1_000.0 / 30)).isEqualTo(4)
    }

    @Test fun `a flame flickering in place is not a falling note`() {
        assertThat(firstFalling(List(60) { if (it % 2 == 0) block(top = 280, r = 255, g = 90, b = 30) else countdown() })).isNull()
    }

    @Test fun `a flame rising up the column is not a falling note`() {
        assertThat(firstFalling(List(12) { block(top = 330 - 7 * it, r = 255, g = 90, b = 30) })).isNull()
    }

    @Test fun `the whole column changing brightness at once is not a falling note`() {
        // Cả nửa trên cột đổi 70 mỗi khung (sáng, sáng hơn, rồi tối lại), đều từ trên xuống dưới.
        assertThat(firstFalling(List(12) { val v = 40 + 70 * (it % 3); block(top = 200, height = 200, r = v, g = v, b = v) })).isNull()
    }

    @Test fun `a gap of more than 50 ms between frames starts the count again`() {
        val frames = List(12) { block(top = 230 + 7 * it) }
        val detector = NoteFallDetector(lanes = 6, noteDelta = 60f, stepsNeeded = 3)
        val times = listOf(0, 17, 33, 100, 117, 133, 150, 167, 183, 200, 217, 233)
        val falling = frames.indices.filter { detector.offer(sampler.sample(frames[it].frame(times[it] * 1_000_000L))) }
        // Khung 3 tới sau 67 ms: đếm lại như khung đầu, nên khung 5, 6, 7 cho ba bước và khung 7 báo nốt rơi.
        assertThat(falling.first()).isEqualTo(7)
    }
}
