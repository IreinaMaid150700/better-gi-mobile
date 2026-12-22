package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.MAX_LANES
import org.junit.Test

/** Spec: có những đoạn dày tới khoảng 30 lần đổi mỗi giây; dưới mức này là không đủ dày. */
private const val MIN_DENSEST_PER_SECOND = 28

class ScenarioGeneratorTest {
    private val seeds = listOf(RANDOM_DEFAULT_SEED, 1L, 2L, 3L, 4L, 5L)
    private val taps = generateTapsScenario()
    private val random = generateRandomScenario()

    /** (làn, lúc nhấn, thời gian giữ) của mọi lần nhấn. */
    private fun holds(s: Scenario): List<Triple<Int, Long, Long>> {
        val downAt = HashMap<Int, Long>()
        val out = ArrayList<Triple<Int, Long, Long>>()
        for (c in s.changes) if (c.down) downAt[c.lane] = c.atMs else out += Triple(c.lane, downAt.getValue(c.lane), c.atMs - downAt.getValue(c.lane))
        return out
    }

    private fun changesIn(s: Scenario, from: Long) = s.changes.count { it.atMs in from until from + 1000 }

    @Test fun `same seed same scenario, other seed differs`() {
        assertThat(generateTapsScenario(5)).isEqualTo(generateTapsScenario(5))
        assertThat(generateRandomScenario(5)).isEqualTo(generateRandomScenario(5))
        assertThat(generateTapsScenario(5).changes).isNotEqualTo(generateTapsScenario(6).changes)
        assertThat(generateRandomScenario(5).changes).isNotEqualTo(generateRandomScenario(6).changes)
    }

    @Test fun `default seeds`() {
        assertThat(RANDOM_DEFAULT_SEED).isEqualTo(20261222L)
        assertThat(random.seed).isEqualTo(20261222L)
        assertThat(random.part).isEqualTo(TouchTestPart.RANDOM)
        assertThat(taps.part).isEqualTo(TouchTestPart.TAPS)
    }

    @Test fun `taps has 1000 presses split 334-333-333`() {
        val h = holds(taps)
        assertThat(h).hasSize(1000)
        val counts = h.groupingBy { it.third }.eachCount()
        assertThat(counts).containsExactly(30L, 334, 50L, 333, 80L, 333)
    }

    @Test fun `taps spaced 200 to 300 ms and never overlap`() {
        val h = holds(taps)
        for (i in 1 until h.size) {
            val gap = h[i].second - h[i - 1].second
            assertThat(gap).isAtLeast(200L)
            assertThat(gap).isAtMost(300L)
            assertThat(h[i].second).isGreaterThan(h[i - 1].second + h[i - 1].third)
        }
        assertThat(h.map { it.first }.toSet()).containsExactly(0, 1, 2, 3, 4, 5)
    }

    private fun checkWellFormed(s: Scenario) {
        assertThat(s.changes.map { it.atMs }).isInOrder()
        for (lane in 0 until MAX_LANES) {
            val seq = s.changes.filter { it.lane == lane }.map { it.down }
            assertThat(seq.size % 2).isEqualTo(0)
            seq.forEachIndexed { i, d -> assertThat(d).isEqualTo(i % 2 == 0) }
        }
        assertThat(s.changes.all { it.lane in 0 until MAX_LANES }).isTrue()
    }

    @Test fun `scenarios are alternating, sorted and in six lanes`() {
        checkWellFormed(taps)
        seeds.forEach { checkWellFormed(generateRandomScenario(it)) }
    }

    @Test fun `random lasts 10 minutes and releases everything before the end`() {
        assertThat(random.changes.last().atMs).isLessThan(RANDOM_DURATION_MS)
        assertThat(random.changes.last().atMs).isGreaterThan(RANDOM_DURATION_MS - 20_000)
        assertThat(random.changes.last().down).isFalse()
    }

    @Test fun `random hold times fit the limits and 0_8 to 1_2 percent are 5 to 10 s on every seed`() {
        for (seed in seeds) {
            val h = holds(generateRandomScenario(seed)).map { it.third }
            assertThat(h.all { it in MIN_HOLD_MS..MAX_NORMAL_HOLD_MS || it in LONG_HOLD_MIN_MS..LONG_HOLD_MAX_MS }).isTrue()
            assertThat(h.any { it in LONG_HOLD_MIN_MS..LONG_HOLD_MAX_MS }).isTrue()
            val share = h.count { it >= LONG_HOLD_MIN_MS }.toDouble() / h.size
            assertThat(share).isAtLeast(0.008)
            assertThat(share).isAtMost(0.012)
        }
    }

    @Test fun `random reaches six lanes held at once on every seed`() {
        for (seed in seeds) {
            var held = 0; var max = 0
            for (c in generateRandomScenario(seed).changes) { held += if (c.down) 1 else -1; max = maxOf(max, held) }
            assertThat(max).isEqualTo(MAX_LANES)
        }
    }

    @Test fun `at least 10 percent of presses are chords of 2 or 3 lanes at the same time on every seed`() {
        for (seed in seeds) {
            val presses = generateRandomScenario(seed).changes.filter { it.down }
            val groups = presses.groupBy { it.atMs }.values
            assertThat(groups.all { it.size <= 3 }).isTrue()
            assertThat(groups.filter { it.size >= 2 }.sumOf { it.size }.toDouble() / presses.size).isAtLeast(0.10)
        }
    }

    @Test fun `release then press of the same lane is at least 30 ms apart on every seed`() {
        for (seed in seeds) {
            val s = generateRandomScenario(seed)
            for (lane in 0 until MAX_LANES) {
                val seq = s.changes.filter { it.lane == lane }
                for (i in 1 until seq.size - 1 step 2) assertThat(seq[i + 1].atMs - seq[i].atMs).isAtLeast(MIN_RETRIGGER_MS)
            }
        }
    }

    @Test fun `average about 8 changes per second and densest second 28 to 32 on every seed`() {
        for (seed in seeds) {
            val s = generateRandomScenario(seed)
            assertThat(s.changes.size / (RANDOM_DURATION_MS / 1000.0)).isWithin(0.8).of(8.0)
            val densest = s.changes.maxOf { changesIn(s, it.atMs) }
            assertThat(densest).isAtLeast(MIN_DENSEST_PER_SECOND)
            assertThat(densest).isAtMost(MAX_CHANGES_PER_SECOND)
        }
    }

    @Test fun `generateScenario picks by part`() {
        assertThat(generateScenario(TouchTestPart.TAPS)).isEqualTo(taps)
        assertThat(generateScenario(TouchTestPart.RANDOM)).isEqualTo(random)
    }
}
