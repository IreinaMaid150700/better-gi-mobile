package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.collect.Range
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

class LaneLightTest {

    private class Probe(val id: Int, val lanes: List<Int>, val sentAtNanos: Long)

    private fun resourceLines(name: String): List<String> =
        requireNotNull(javaClass.getResourceAsStream("/music/$name")) { "missing $name" }
            .bufferedReader().readLines().filter { it.isNotBlank() && !it.startsWith("#") }.drop(1)

    /** Vành trong của 6 làn quanh 5 lần chạm thử của Lần A (chủ chơi lại, 2026-12-23 18:20). */
    private val lanA: List<RingFrame> = resourceLines("lan-a-ring35.csv").map { line ->
        val v = line.split(',')
        RingFrame(v[0].toLong(), IntArray(18) { v[it + 1].toInt() })
    }

    private val lanAProbes: List<Probe> = resourceLines("lan-a-probes.csv").map { line ->
        val v = line.split(',')
        Probe(v[0].toInt(), v[1].split(' ').map { it.toInt() }, v[2].toLong())
    }

    @Test fun `on the Lan A probes every touched lane lights up 47 to 62 ms after sending and no other lane does`() {
        assertThat(lanAProbes).hasSize(5)
        var lit = 0
        for (probe in lanAProbes) {
            for (lane in 0 until 6) {
                val at = LaneLight.firstLitAt(lanA, lane, probe.sentAtNanos)
                if (lane in probe.lanes) {
                    assertWithMessage("probe ${probe.id} lane $lane").that(at).isNotNull()
                    val ms = (at!! - probe.sentAtNanos) / 1_000_000.0
                    assertWithMessage("probe ${probe.id} lane $lane").that(ms).isIn(Range.closed(47.0, 62.0))
                    lit++
                } else {
                    assertWithMessage("probe ${probe.id} untouched lane $lane").that(at).isNull()
                }
            }
        }
        assertThat(lit).isEqualTo(10)
    }

    private val ms = 1_000_000L

    /** Khung mà mọi làn có vành trong xám đều mức [level]. */
    private fun frame(atMs: Long, level: Int) = RingFrame(atMs * ms, IntArray(18) { level })

    @Test fun `a ring that rises by 30 lights up, one that rises by 29 does not`() {
        val before = (0L..90L step 10).map { frame(it, 200) }
        assertThat(LaneLight.firstLitAt(before + frame(150, 230), lane = 0, sentAtNanos = 100 * ms)).isEqualTo(150 * ms)
        assertThat(LaneLight.firstLitAt(before + frame(150, 229), lane = 0, sentAtNanos = 100 * ms)).isNull()
    }

    @Test fun `only frames up to 150 ms after sending are searched`() {
        val before = (0L..90L step 10).map { frame(it, 200) }
        assertThat(LaneLight.firstLitAt(before + frame(250, 255), lane = 0, sentAtNanos = 100 * ms)).isEqualTo(250 * ms)
        assertThat(LaneLight.firstLitAt(before + frame(251, 255), lane = 0, sentAtNanos = 100 * ms)).isNull()
        assertThat(LaneLight.firstLitAt(before + frame(100, 255), lane = 0, sentAtNanos = 100 * ms)).isNull()
    }

    @Test fun `the reference is the median of the 100 ms before sending, so one bright frame there does not move it`() {
        val before = (0L..90L step 10).map { frame(it, if (it == 50L) 255 else 200) }
        assertThat(LaneLight.reference(before, lane = 0, sentAtNanos = 100 * ms)).isEqualTo(200f)
        // Khung sáng trước cửa sổ 100 ms không tính vào nền.
        val older = listOf(frame(-50, 255), frame(-20, 255)) + before
        assertThat(LaneLight.reference(older, lane = 0, sentAtNanos = 100 * ms)).isEqualTo(200f)
        assertThat(LaneLight.reference(emptyList(), lane = 0, sentAtNanos = 100 * ms)).isNull()
    }

    @Test fun `the level is the mean of red, green and blue of the inner ring`() {
        val ring = IntArray(18).also { it[3] = 30; it[4] = 60; it[5] = 90 }
        assertThat(LaneLight.level(ring, lane = 1)).isEqualTo(60f)
    }
}
