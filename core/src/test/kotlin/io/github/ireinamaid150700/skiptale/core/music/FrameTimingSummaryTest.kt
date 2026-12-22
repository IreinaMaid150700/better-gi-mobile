package io.github.ireinamaid150700.skiptale.core.music

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class FrameTimingSummaryTest {
    private val frameNs = 1_000_000_000L / 60

    @Test
    fun `an even 60 fps sequence gives 60 fps and equal intervals`() {
        // 61 khung cách đúng 1/60 s: 60 khoảng, tổng 1000 ms (làm tròn xuống ns), fps ≈ 60.
        val ts = LongArray(61) { it * frameNs }
        val proc = LongArray(61) { 1_000_000L }
        val t = frameTiming(ts, proc)!!
        assertThat(t.frames).isEqualTo(61)
        assertThat(t.fps).isWithin(0.01).of(60.0)
        assertThat(t.intervalP50Ms).isWithin(1e-6).of(frameNs / 1e6)
        assertThat(t.intervalP99Ms).isWithin(1e-6).of(frameNs / 1e6)
        assertThat(t.processingP95Ms).isWithin(1e-9).of(1.0)
    }

    @Test
    fun `one frame 50 ms late shows in p99 while p50 stays the same`() {
        // 50 khoảng: 49 khoảng 16 ms và 1 khoảng 50 ms. p99 rank = ceil(99*50/100) = 50 → khoảng lớn nhất, 50 ms.
        // p50 rank = 25 → 16 ms.
        val gaps = LongArray(50) { 16_000_000L }
        gaps[10] = 50_000_000L
        val ts = LongArray(51)
        for (i in 1..50) ts[i] = ts[i - 1] + gaps[i - 1]
        val t = frameTiming(ts, LongArray(51))!!
        assertThat(t.intervalP50Ms).isWithin(1e-9).of(16.0)
        assertThat(t.intervalP99Ms).isWithin(1e-9).of(50.0)
    }

    @Test
    fun `fewer than two frames gives null`() {
        assertThat(frameTiming(LongArray(0), LongArray(0))).isNull()
        assertThat(frameTiming(longArrayOf(5), longArrayOf(1))).isNull()
    }

    @Test
    fun `arrays of different lengths throw`() {
        assertThrows(IllegalArgumentException::class.java) {
            frameTiming(longArrayOf(1, 2, 3), longArrayOf(1, 2))
        }
    }
}
