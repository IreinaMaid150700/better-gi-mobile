package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.util.Random
import kotlin.math.max
import kotlin.math.min

class FallSpeedEstimatorTest {
    private val blockPx = 8
    private val blocks = 50 // cột cao 400 px
    private val frameNs = 1_000_000_000L / 60

    /** Độ sáng nền khác nhau theo từng khối, để thử việc trừ nền. */
    private fun background(lane: Int, b: Int) = 30f + ((b * 7 + lane * 3) % 11)

    /** Khối `b` sáng 200 theo phần diện tích bị nốt `[top, top+30)` phủ, cộng nhiễu ±1,5. */
    private fun frame(i: Int, notesTop: List<List<Double>>, rnd: Random, withNotes: Boolean): ProfileFrame {
        val tMs = i * frameNs / 1e6
        val lanes = notesTop.mapIndexed { lane, tops ->
            FloatArray(blocks) { b ->
                var v = background(lane, b)
                if (withNotes) {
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

    private fun frames(count: Int, withNotes: Boolean = true): List<ProfileFrame> {
        val rnd = Random(7)
        // Mỗi làn có chuỗi nốt cách nhau không đều, nốt đầu ở trên đỉnh cột.
        val notes = List(2) { lane ->
            var y = -30.0 - lane * 40
            List(14) { y -= 60 + rnd.nextInt(140); y }
        }
        return List(count) { frame(it, notes, rnd, withNotes) }
    }

    @Test
    fun `not 30 px roi deu 0,8 px moi ms o 60 khung moi giay thi sai khong qua 5 phan tram`() {
        // 120 khung × 2 làn; khối 8 px, mỗi cặp dời 0,8 × 16,67 ≈ 13,3 px ≈ 1,67 khối.
        val est = estimateFallSpeed(frames(120), blockPx)!!
        assertThat(abs(est - SPEED) / SPEED).isLessThan(0.05)
    }

    @Test
    fun `chi co nen dung yen khong co not thi null`() {
        assertThat(estimateFallSpeed(frames(120, withNotes = false), blockPx)).isNull()
    }

    @Test
    fun `duoi so cap toi thieu thi null`() {
        assertThat(estimateFallSpeed(frames(120).take(6), blockPx)).isNull()
        assertThat(estimateFallSpeed(frames(120), blockPx, minPairs = 100_000)).isNull()
    }

    private fun abs(x: Double) = if (x < 0) -x else x

    private companion object {
        const val SPEED = 0.8
    }
}
