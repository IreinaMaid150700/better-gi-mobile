package io.github.ireinamaid150700.skiptale.core.touchtest

import com.google.common.truth.Truth.assertThat
import io.github.ireinamaid150700.skiptale.core.touch.LaneChange
import org.junit.Test

class ScenarioGeneratorTest {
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
        for (lane in 0..5) {
            val seq = s.changes.filter { it.lane == lane }.map { it.down }
            assertThat(seq.size % 2).isEqualTo(0)
            seq.forEachIndexed { i, d -> assertThat(d).isEqualTo(i % 2 == 0) }
        }
        assertThat(s.changes.all { it.lane in 0..5 }).isTrue()
    }

    @Test fun `scenarios are alternating, sorted and in six lanes`() {
        checkWellFormed(taps)
        checkWellFormed(random)
    }

    @Test fun `random lasts 10 minutes and releases everything before the end`() {
        assertThat(random.changes.last().atMs).isLessThan(RANDOM_DURATION_MS)
        assertThat(random.changes.last().atMs).isGreaterThan(RANDOM_DURATION_MS - 20_000)
        assertThat(random.changes.last().down).isFalse()
    }

    @Test fun `random hold times fit the limits and about 1 percent are 5 to 10 s`() {
        val h = holds(random).map { it.third }
        assertThat(h.all { it in 50L..3000L || it in 5000L..10000L }).isTrue()
        val long = h.count { it >= 5000 }
        assertThat(long.toDouble() / h.size).isIn(com.google.common.collect.Range.closed(0.005, 0.02))
    }

    @Test fun `random reaches six lanes held at once`() {
        var held = 0; var max = 0
        for (c in random.changes) { held += if (c.down) 1 else -1; max = maxOf(max, held) }
        assertThat(max).isEqualTo(6)
    }

    @Test fun `at least 10 percent of presses are chords of 2 or 3 lanes at the same time`() {
        val presses = random.changes.filter { it.down }
        val groups = presses.groupBy { it.atMs }.values
        assertThat(groups.all { it.size <= 3 }).isTrue()
        val chordPresses = groups.filter { it.size >= 2 }.sumOf { it.size }
        assertThat(chordPresses.toDouble() / presses.size).isAtLeast(0.10)
    }

    @Test fun `release then press of the same lane is at least 30 ms apart`() {
        for (lane in 0..5) {
            val seq = random.changes.filter { it.lane == lane }
            for (i in 1 until seq.size step 2) {
                if (i + 1 < seq.size) assertThat(seq[i + 1].atMs - seq[i].atMs).isAtLeast(30L)
            }
        }
    }

    @Test fun `average about 8 changes per second with bursts of 30 or more`() {
        val perSecond = random.changes.size / (RANDOM_DURATION_MS / 1000.0)
        assertThat(perSecond).isWithin(1.0).of(8.0)
        val densest = random.changes.maxOf { changesIn(random, it.atMs) }
        assertThat(densest).isAtLeast(30)
    }

    @Test fun `other seeds also satisfy the random constraints`() {
        for (seed in listOf(1L, 2L, 3L)) {
            val s = generateRandomScenario(seed)
            checkWellFormed(s)
            assertThat(s.changes.size / 600.0).isWithin(1.5).of(8.0)
            assertThat(s.changes.maxOf { changesIn(s, it.atMs) }).isAtLeast(30)
            val presses = s.changes.filter { it.down }
            val chords = presses.groupBy { it.atMs }.values.filter { it.size >= 2 }.sumOf { it.size }
            assertThat(chords.toDouble() / presses.size).isAtLeast(0.10)
        }
    }

    @Test fun `generateScenario picks by part`() {
        assertThat(generateScenario(TouchTestPart.TAPS)).isEqualTo(taps)
        assertThat(generateScenario(TouchTestPart.RANDOM)).isEqualTo(random)
        val c: LaneChange = random.changes.first()
        assertThat(c.down).isTrue()
    }
}
