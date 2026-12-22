package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Random
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class FallSpeedEstimatorTest {
    private val blockPx = 8
    private val blocks = 50 // cột cao 400 px
    private val frameNs = 1_000_000_000L / 60

    /** Độ sáng nền khác nhau theo từng khối, để thử việc trừ nền. */
    private fun background(lane: Int, b: Int) = 30f + ((b * 7 + lane * 3) % 11)

    /** Khối `b` sáng 200 theo phần diện tích bị nốt `[top, top+30)` phủ, cộng nhiễu ±1,5. */
    private fun frame(i: Int, notesTop: List<List<Double>>, rnd: Random, noteLanes: Set<Int>, flicker: Float): ProfileFrame {
        val tMs = i * frameNs / 1e6
        val lanes = notesTop.mapIndexed { lane, tops ->
            // Nền nhấp nháy: cả cột lệch cùng một lượng, ngẫu nhiên theo từng khung và từng làn.
            val shift = if (flicker > 0f) (rnd.nextFloat() * 2 - 1) * flicker else 0f
            FloatArray(blocks) { b ->
                var v = background(lane, b) + shift
                if (lane in noteLanes) {
                    for (t in tops) {
                        val top = t + SPEED * tMs
                        val cover = max(0.0, min((b + 1) * blockPx.toDouble(), top + 30) - max(b * blockPx.toDouble(), top))
                        v += (170 * cover / blockPx).toFloat()
                    }
                }
                v + (rnd.nextFloat() - 0.5f) * 3f
            }
        }
        return ProfileFrame(i * frameNs, lanes)
    }

    private fun frames(
        count: Int,
        laneCount: Int = 2,
        noteLanes: Set<Int> = (0 until laneCount).toSet(),
        flicker: Float = 0f,
    ): List<ProfileFrame> {
        val rnd = Random(7)
        // Mỗi làn có chuỗi nốt cách nhau không đều, nốt đầu ở trên đỉnh cột.
        val notes = List(laneCount) { lane ->
            var y = -30.0 - lane * 40
            List(14) { y -= 60 + rnd.nextInt(140); y }
        }
        return List(count) { frame(it, notes, rnd, noteLanes, flicker) }
    }

    @Test
    fun `30 px note falling at 0_8 px per ms at 60 fps is estimated within 5 percent`() {
        // 120 khung × 2 làn; khối 8 px, mỗi cặp dời 0,8 × 16,67 ≈ 13,3 px ≈ 1,67 khối.
        val est = estimateFallSpeed(frames(120), blockPx)!!
        assertThat(abs(est - SPEED) / SPEED).isLessThan(0.05)
    }

    @Test
    fun `static background without notes gives null`() {
        assertThat(estimateFallSpeed(frames(120, noteLanes = emptySet()), blockPx)).isNull()
    }

    @Test
    fun `flickering background without notes gives null`() {
        // Cả cột sáng tối ±8 theo từng khung, không có nốt: phần dư phẳng, không có đỉnh tương quan thật.
        assertThat(estimateFallSpeed(frames(120, laneCount = 6, noteLanes = emptySet(), flicker = 8f), blockPx)).isNull()
    }

    @Test
    fun `flicker of 15 with a note on one of six lanes is estimated within 10 percent`() {
        val est = estimateFallSpeed(frames(120, laneCount = 6, noteLanes = setOf(2), flicker = 15f), blockPx)!!
        assertThat(abs(est - SPEED) / SPEED).isLessThan(0.10)
    }

    @Test
    fun `fewer pairs than the minimum gives null`() {
        assertThat(estimateFallSpeed(frames(120).take(6), blockPx)).isNull()
        assertThat(estimateFallSpeed(frames(120), blockPx, minPairs = 100_000)).isNull()
    }

    private companion object {
        const val SPEED = 0.8
    }
}
